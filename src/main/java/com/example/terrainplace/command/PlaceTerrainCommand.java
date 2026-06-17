package com.example.terrainplace.command;

import com.example.terrainplace.gen.TerrainAwareChunkGenerator;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceKeyArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

// Registers /placeterrain structure <id> [pos]. Works like vanilla /place structure,
// but generation runs through a TerrainAwareChunkGenerator so heights come from the
// real terrain instead of the seed.
public final class PlaceTerrainCommand {
    private static final SimpleCommandExceptionType ERROR_FAILED =
        new SimpleCommandExceptionType(Component.translatable("commands.place.structure.failed"));
    private static final SimpleCommandExceptionType ERROR_UNLOADED =
        new SimpleCommandExceptionType(Component.literal(
            "Cannot place a structure into unloaded chunks. Move closer to the target area and try again."));
    private static final SimpleCommandExceptionType ERROR_NOTHING_TO_UNDO =
        new SimpleCommandExceptionType(Component.literal("Nothing to undo in this dimension."));

    /** JigsawStructure.maxDepth (the JSON "size" field), used to scale villages on demand. */
    private static final Field MAX_DEPTH_FIELD = findMaxDepthField();

    private PlaceTerrainCommand() {
    }

    private static Field findMaxDepthField() {
        try {
            Field field = JigsawStructure.class.getDeclaredField("maxDepth");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null; // size override simply becomes a no-op if this ever fails
        }
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext buildContext) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("placeterrain")
            .requires(source -> source.hasPermission(2));

        root.then(Commands.literal("structure")
            .then(Commands.argument("structure", ResourceKeyArgument.key(Registries.STRUCTURE))
                .executes(ctx -> placeStructure(
                    ctx.getSource(),
                    ResourceKeyArgument.getStructure(ctx, "structure"),
                    BlockPos.containing(ctx.getSource().getPosition()),
                    null))
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                    .executes(ctx -> placeStructure(
                        ctx.getSource(),
                        ResourceKeyArgument.getStructure(ctx, "structure"),
                        BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                        null))
                    // Optional size = jigsaw "max depth" (how far a village expands).
                    // Vanilla codec allows 0..20; default for most villages is ~6.
                    .then(Commands.argument("size", IntegerArgumentType.integer(1, 20))
                        .executes(ctx -> placeStructure(
                            ctx.getSource(),
                            ResourceKeyArgument.getStructure(ctx, "structure"),
                            BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                            IntegerArgumentType.getInteger(ctx, "size")))))));

        root.then(Commands.literal("undo")
            .executes(ctx -> undo(ctx.getSource())));

        dispatcher.register(root);
    }

    private static int undo(CommandSourceStack source) throws CommandSyntaxException {
        ServerLevel level = source.getLevel();
        PlacementHistory.Snapshot snapshot = PlacementHistory.undoLast(level);
        if (snapshot == null) {
            throw ERROR_NOTHING_TO_UNDO.create();
        }
        source.sendSuccess(() -> Component.literal(
            "Undid " + snapshot.label() + " (" + snapshot.blockCount() + " blocks restored)."), true);
        return 1;
    }

    private static int placeStructure(CommandSourceStack source, Holder.Reference<Structure> structureHolder, BlockPos pos, Integer size)
        throws CommandSyntaxException {
        ServerLevel level = source.getLevel();
        Structure structure = structureHolder.value();

        ChunkGenerator realGenerator = level.getChunkSource().getGenerator();
        ChunkGenerator terrainGenerator = new TerrainAwareChunkGenerator(realGenerator, level);

        // Height queries resolve against the live world now, so the start point lands
        // on the real surface. Biome filter stays open, same as vanilla /place.
        Supplier<StructureStart> generate = () -> structure.generate(
            source.registryAccess(),
            terrainGenerator,
            terrainGenerator.getBiomeSource(),
            level.getChunkSource().randomState(),
            level.getStructureManager(),
            level.getSeed(),
            new ChunkPos(pos),
            0,
            level,
            biome -> true
        );

        StructureStart start;
        if (size != null && structure instanceof JigsawStructure jigsaw) {
            // Scale the structure by temporarily overriding the jigsaw max-depth.
            start = generateWithMaxDepth(jigsaw, size, generate);
        } else {
            if (size != null) {
                source.sendSuccess(() -> Component.literal(
                    "Note: size only affects jigsaw structures (villages, etc.); placing at default size."), false);
            }
            start = generate.get();
        }

        if (!start.isValid()) {
            throw ERROR_FAILED.create();
        }

        BoundingBox box = start.getBoundingBox();
        ChunkPos minChunk = new ChunkPos(SectionPos.blockToSectionCoord(box.minX()), SectionPos.blockToSectionCoord(box.minZ()));
        ChunkPos maxChunk = new ChunkPos(SectionPos.blockToSectionCoord(box.maxX()), SectionPos.blockToSectionCoord(box.maxZ()));

        if (ChunkPos.rangeClosed(minChunk, maxChunk).anyMatch(cp -> !level.getChunkSource().hasChunk(cp.x, cp.z))) {
            throw ERROR_UNLOADED.create();
        }

        // Snapshot before touching anything, so /placeterrain undo can restore the
        // structure, the cleared vegetation, and the lifted trees in one go.
        BoundingBox region = PlacementHistory.affectedRegion(level, box);
        PlacementHistory.Snapshot snapshot =
            PlacementHistory.capture(level, region, structureHolder.key().location().toString());

        // Path/street pieces snap to the world's live WORLD_SURFACE heightmap via a gravity
        // processor, which counts whatever's standing in the column. So we clear vegetation
        // for good (expected when placing a structure) and lift trees out temporarily, so
        // the heightmap reads bare ground and the structure generates under them.
        List<SavedBlock> liftedTrees = prepareFootprint(level, box);

        // Stamp the structure into every chunk it touches, using the terrain-aware
        // generator again so terrain-matching pieces also follow the real surface.
        ChunkPos.rangeClosed(minChunk, maxChunk).forEach(cp ->
            start.placeInChunk(
                level,
                level.structureManager(),
                terrainGenerator,
                level.getRandom(),
                new BoundingBox(
                    cp.getMinBlockX(), level.getMinBuildHeight(), cp.getMinBlockZ(),
                    cp.getMaxBlockX(), level.getMaxBuildHeight(), cp.getMaxBlockZ()),
                cp));

        // Give building pieces on a slope a foundation down to solid ground, so the
        // downhill side doesn't float. Skip paths, they already follow the surface.
        // Has to happen before trees go back, or a trunk could land inside the fill.
        addBuildingFoundations(level, start);

        // Put trees back, but only into space the structure left empty.
        restoreTrees(level, liftedTrees);

        if (snapshot != null) {
            PlacementHistory.push(level, snapshot);
        } else {
            source.sendSuccess(() -> Component.literal(
                "Note: this placement is too large to keep an undo snapshot."), false);
        }

        source.sendSuccess(() -> Component.translatable(
            "commands.place.structure.success",
            structureHolder.key().location().toString(),
            box.minX(), box.minY(), box.minZ()), true);
        return 1;
    }

    // Temporarily overrides the jigsaw's max-depth so one placement can be bigger or
    // smaller than the structure's baked-in size. maxDepth gets read synchronously
    // inside structure.generate(), and commands run on the server thread, so the
    // override window is tiny — always restored in the finally block.
    private static StructureStart generateWithMaxDepth(JigsawStructure jigsaw, int depth, Supplier<StructureStart> generate) {
        if (MAX_DEPTH_FIELD == null) {
            return generate.get(); // reflection unavailable: fall back to default size
        }
        try {
            int original = MAX_DEPTH_FIELD.getInt(jigsaw);
            try {
                MAX_DEPTH_FIELD.setInt(jigsaw, depth);
                return generate.get();
            } finally {
                MAX_DEPTH_FIELD.setInt(jigsaw, original);
            }
        } catch (IllegalAccessException e) {
            return generate.get();
        }
    }

    private static final int EDIT_FLAGS =
        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    /** A block we removed and intend to put back later. */
    private record SavedBlock(BlockPos pos, BlockState state) {
    }

    // Walks every column in the footprint down to the first solid ground: removes
    // decoration (grass, flowers, snow, vines...) for good, and lifts out tree blocks
    // (recording them so restoreTrees can put them back). Fluids are left alone so we
    // don't drain lakes. End result: the heightmap reads bare ground everywhere, even
    // where a tree used to stand.
    private static List<SavedBlock> prepareFootprint(ServerLevel level, BoundingBox box) {
        List<SavedBlock> liftedTrees = new ArrayList<>();
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minY = level.getMinBuildHeight();
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y >= minY; y--) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (state.isAir()) {
                        continue;
                    }
                    if (isTreePart(state)) {
                        liftedTrees.add(new SavedBlock(cursor.immutable(), state));
                        level.setBlock(cursor, air, EDIT_FLAGS);
                        continue; // keep descending past the rest of the tree
                    }
                    if (!state.blocksMotion() && state.getFluidState().isEmpty()) {
                        level.setBlock(cursor, air, EDIT_FLAGS); // plant / flower / snow layer
                        continue;
                    }
                    break; // reached solid ground or a fluid surface; stop here
                }
            }
        }
        return liftedTrees;
    }

    /** Puts lifted tree blocks back, but only where the structure left empty space. */
    private static void restoreTrees(ServerLevel level, List<SavedBlock> trees) {
        for (SavedBlock tree : trees) {
            if (level.getBlockState(tree.pos()).isAir()) {
                level.setBlock(tree.pos(), tree.state(), EDIT_FLAGS);
            }
        }
    }

    private static boolean isTreePart(BlockState state) {
        return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES);
    }

    // Weighted foundation palettes, picked per column from the actual ground block.
    // Works for any biome/mod without knowing about it — modded biomes mostly reuse
    // vanilla surface blocks, and anything unknown just blends with whatever's there.
    private static final BlockState[] DIRT_MIX = weighted(
        Blocks.DIRT, 6, Blocks.COARSE_DIRT, 3, Blocks.COBBLESTONE, 1);
    private static final BlockState[] SAND_MIX = weighted(
        Blocks.SAND, 6, Blocks.SANDSTONE, 3, Blocks.SMOOTH_SANDSTONE, 1);
    private static final BlockState[] RED_SAND_MIX = weighted(
        Blocks.RED_SAND, 6, Blocks.RED_SANDSTONE, 3, Blocks.SMOOTH_RED_SANDSTONE, 1);
    private static final BlockState[] STONE_MIX = weighted(
        Blocks.COBBLESTONE, 5, Blocks.STONE, 3, Blocks.DIRT, 2);
    private static final BlockState[] GRAVEL_MIX = weighted(
        Blocks.GRAVEL, 5, Blocks.DIRT, 3, Blocks.COARSE_DIRT, 2);

    /** Safety cap so a building on a cliff edge can't spawn a foundation pillar to bedrock. */
    private static final int MAX_FOUNDATION_DEPTH = 96;

    /** Builds a flat weighted palette: each (block, weight) pair is repeated {@code weight} times. */
    private static BlockState[] weighted(Object... blockThenWeight) {
        java.util.List<BlockState> out = new ArrayList<>();
        for (int i = 0; i < blockThenWeight.length; i += 2) {
            BlockState state = ((Block) blockThenWeight[i]).defaultBlockState();
            int weight = (int) blockThenWeight[i + 1];
            for (int w = 0; w < weight; w++) {
                out.add(state);
            }
        }
        return out.toArray(new BlockState[0]);
    }

    /** Picks the foundation palette that blends with the ground the building landed on. */
    private static BlockState[] foundationPalette(BlockState ground) {
        if (ground.is(BlockTags.SAND)) {
            return ground.is(Blocks.RED_SAND) ? RED_SAND_MIX : SAND_MIX;
        }
        if (ground.is(BlockTags.DIRT)) {
            return DIRT_MIX; // grass_block, dirt, podzol, mud, moss, mycelium, ...
        }
        if (ground.is(Blocks.GRAVEL)) {
            return GRAVEL_MIX;
        }
        if (ground.is(BlockTags.BASE_STONE_OVERWORLD)) {
            return STONE_MIX; // stone, granite, andesite, deepslate, tuff, ...
        }
        if (ground.is(Blocks.SNOW_BLOCK) || ground.is(Blocks.POWDER_SNOW)) {
            return DIRT_MIX; // snowy villages have dirt foundations with snow left on top
        }
        // Unknown/modded surface: just use the ground block itself plus a little dirt.
        return new BlockState[] {
            ground, ground, ground, ground, ground, ground, ground,
            Blocks.DIRT.defaultBlockState(),
            Blocks.COARSE_DIRT.defaultBlockState(),
        };
    }

    // Fills the gap under building pieces that ended up floating (e.g. the downhill
    // side of a slope) down to the first solid block, themed from the ground it lands
    // on. Only fills columns the building actually occupies — no courtyards/overhangs —
    // and skips paths/terrain-matching pieces, which already follow the surface.
    private static void addBuildingFoundations(ServerLevel level, StructureStart start) {
        int worldMinY = level.getMinBuildHeight();
        RandomSource random = level.getRandom();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (StructurePiece piece : start.getPieces()) {
            if (!isBuildingPiece(piece)) {
                continue;
            }
            BoundingBox pb = piece.getBoundingBox();
            int baseY = pb.minY();
            int limit = Math.max(worldMinY, baseY - MAX_FOUNDATION_DEPTH);
            for (int x = pb.minX(); x <= pb.maxX(); x++) {
                for (int z = pb.minZ(); z <= pb.maxZ(); z++) {
                    // Skip columns with no base block — overhangs, open interiors, etc.
                    BlockState base = level.getBlockState(cursor.set(x, baseY, z));
                    if (base.isAir() || !base.getFluidState().isEmpty()) {
                        continue;
                    }
                    // Find the solid ground below to theme and bound the foundation.
                    BlockState ground = null;
                    int groundY = limit - 1;
                    for (int y = baseY - 1; y >= limit; y--) {
                        BlockState s = level.getBlockState(cursor.set(x, y, z));
                        if (s.blocksMotion() && s.getFluidState().isEmpty()) {
                            ground = s;
                            groundY = y;
                            break;
                        }
                    }
                    if (groundY >= baseY - 1) {
                        continue; // already resting on solid ground; no gap to fill
                    }
                    BlockState[] palette = (ground != null) ? foundationPalette(ground) : DIRT_MIX;
                    int fillBottom = (ground != null) ? groundY + 1 : limit;
                    for (int y = baseY - 1; y >= fillBottom; y--) {
                        BlockState fill = palette[random.nextInt(palette.length)];
                        level.setBlock(cursor.set(x, y, z), fill, EDIT_FLAGS);
                    }
                }
            }
        }
    }

    /** A "building" is a rigid jigsaw piece; non-jigsaw pieces are treated as buildings too. */
    private static boolean isBuildingPiece(StructurePiece piece) {
        if (piece instanceof PoolElementStructurePiece pool) {
            return pool.getElement().getProjection() == StructureTemplatePool.Projection.RIGID;
        }
        return true;
    }
}
