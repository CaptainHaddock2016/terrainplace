package com.example.terrainplace.gen;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import java.util.List;
import java.util.concurrent.CompletableFuture;

// Wraps the world's real generator, but answers "where is the ground?" from the
// actual generated terrain instead of the seed/noise. Vanilla /place structure asks
// the chunk generator for surface height, which on a noise generator comes from the
// seed — wrong for worlds that were hand-edited, imported, or made by a different
// generator. Overriding getBaseHeight/getBaseColumn to read the live world fixes both
// the structure's start point and any terrain-matching jigsaw pieces that re-query
// height while placing.
//
// Built fresh for a single command, never serialized, so codec() is unsupported.
// Everything that isn't a height query just forwards to the wrapped generator.
public class TerrainAwareChunkGenerator extends ChunkGenerator {
    private final ChunkGenerator delegate;
    private final ServerLevel level;

    public TerrainAwareChunkGenerator(ChunkGenerator delegate, ServerLevel level) {
        super(delegate.getBiomeSource());
        this.delegate = delegate;
        this.level = level;
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heightAccessor, RandomState random) {
        // Vanilla returns the seed-predicted surface; we return the first free block
        // above the real, solid terrain. We can't just read the loaded heightmap
        // directly either — it counts tall grass, flowers, snow, leaves, which is
        // exactly what makes buildings float and paths look ragged. So we scan down
        // to the first block that's actually ground.
        return solidGroundHeight(x, z) + 1;
    }

    /** Y of the topmost block in this column that counts as real, solid ground. */
    private int solidGroundHeight(int x, int z) {
        int minY = level.getMinBuildHeight();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        // Start at the very top non-air block and walk down past any decoration.
        for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y >= minY; y--) {
            if (isTerrainSurface(level.getBlockState(cursor.set(x, y, z)))) {
                return y;
            }
        }
        return minY;
    }

    /** True for solid ground; false for air, fluids, plants/snow and tree parts. */
    private static boolean isTerrainSurface(BlockState state) {
        if (state.isAir() || !state.blocksMotion()) {
            return false; // air, water/lava, tall grass, flowers, thin snow, torches, ...
        }
        return !state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS); // skip trees
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heightAccessor, RandomState random) {
        // Build the column from real world blocks, so structures that probe individual
        // blocks (desert temples checking for ground, say) behave correctly.
        int minY = level.getMinBuildHeight();
        int total = level.getHeight();
        BlockState[] column = new BlockState[total];
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < total; i++) {
            column[i] = level.getBlockState(cursor.set(x, minY + i, z));
        }
        return new NoiseColumn(minY, column);
    }

    // Everything below just forwards to the real generator. Not actually called by
    // /placeterrain (we never generate fresh chunks) but the abstract class needs it.
    // If a Minecraft version bump breaks these signatures, just match the new ones.

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        throw new UnsupportedOperationException("TerrainAwareChunkGenerator is transient and not serializable");
    }

    @Override
    public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager biomeManager,
                             StructureManager structureManager, ChunkAccess chunk, GenerationStep.Carving step) {
        delegate.applyCarvers(region, seed, random, biomeManager, structureManager, chunk, step);
    }

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structureManager, RandomState random, ChunkAccess chunk) {
        delegate.buildSurface(region, structureManager, random, chunk);
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {
        delegate.spawnOriginalMobs(region);
    }

    @Override
    public int getGenDepth() {
        return delegate.getGenDepth();
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState randomState,
                                                        StructureManager structureManager, ChunkAccess chunk) {
        return delegate.fillFromNoise(blender, randomState, structureManager, chunk);
    }

    @Override
    public int getSeaLevel() {
        return delegate.getSeaLevel();
    }

    @Override
    public int getMinY() {
        return delegate.getMinY();
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
        delegate.addDebugScreenInfo(info, random, pos);
    }
}
