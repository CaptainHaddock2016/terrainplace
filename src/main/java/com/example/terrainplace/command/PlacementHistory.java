package com.example.terrainplace.command;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

// Per-dimension, in-memory undo history for /placeterrain. We snapshot every block a
// placement can touch before it happens, so undo just writes them back — structure,
// cleared vegetation, lifted trees, all reverted in one shot.
//
// Lives only in memory, lost on server/world restart. Doesn't preserve block-entity contents
// of the original terrain (rarely has any); the structure's own block entities just get
// removed when we restore over them.
public final class PlacementHistory {
    /** How many recent placements to keep undoable per dimension. */
    private static final int MAX_HISTORY = 8;
    /** Don't keep an undo snapshot for placements larger than this, to bound memory use. */
    private static final long MAX_SNAPSHOT_BLOCKS = 6_000_000L;
    private static final int EDIT_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private static final Map<ResourceKey<Level>, Deque<Snapshot>> HISTORY = new HashMap<>();

    private PlacementHistory() {
    }

    /** A captured region of blocks, plus a human-readable label for messages. */
    public record Snapshot(BoundingBox region, BlockState[] states, String label) {
        public int blockCount() {
            return states.length;
        }
    }

    // The volume a placement can touch: the structure's box, extended up to the tallest
    // surface block (e.g. a tree canopy) in the footprint, so cleared vegetation and
    // lifted/restored trees are covered too.
    public static BoundingBox affectedRegion(ServerLevel level, BoundingBox box) {
        int top = box.maxY();
        int bottom = box.minY();
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                top = Math.max(top, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z));
                // Foundations can dig down to the lowest solid ground, so cover that too.
                bottom = Math.min(bottom, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z));
            }
        }
        int minY = Math.max(level.getMinBuildHeight(), bottom - 1);
        int maxY = Math.min(top, level.getMaxBuildHeight() - 1);
        return new BoundingBox(box.minX(), minY, box.minZ(), box.maxX(), maxY, box.maxZ());
    }

    /** Snapshots the region's current blocks. Returns {@code null} if it's too large to keep. */
    public static Snapshot capture(ServerLevel level, BoundingBox region, String label) {
        long volume = (long) region.getXSpan() * region.getYSpan() * region.getZSpan();
        if (volume <= 0 || volume > MAX_SNAPSHOT_BLOCKS) {
            return null;
        }
        BlockState[] states = new BlockState[(int) volume];
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int i = 0;
        for (int y = region.minY(); y <= region.maxY(); y++) {
            for (int z = region.minZ(); z <= region.maxZ(); z++) {
                for (int x = region.minX(); x <= region.maxX(); x++) {
                    states[i++] = level.getBlockState(cursor.set(x, y, z));
                }
            }
        }
        return new Snapshot(region, states, label);
    }

    public static void push(ServerLevel level, Snapshot snapshot) {
        Deque<Snapshot> stack = HISTORY.computeIfAbsent(level.dimension(), k -> new ArrayDeque<>());
        stack.addLast(snapshot);
        while (stack.size() > MAX_HISTORY) {
            stack.removeFirst();
        }
    }

    /** Pops the most recent snapshot for this dimension and writes its blocks back. */
    public static Snapshot undoLast(ServerLevel level) {
        Deque<Snapshot> stack = HISTORY.get(level.dimension());
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        Snapshot snapshot = stack.removeLast();
        BoundingBox region = snapshot.region();
        BlockState[] states = snapshot.states();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int i = 0;
        for (int y = region.minY(); y <= region.maxY(); y++) {
            for (int z = region.minZ(); z <= region.maxZ(); z++) {
                for (int x = region.minX(); x <= region.maxX(); x++) {
                    level.setBlock(cursor.set(x, y, z), states[i++], EDIT_FLAGS);
                }
            }
        }
        return snapshot;
    }
}
