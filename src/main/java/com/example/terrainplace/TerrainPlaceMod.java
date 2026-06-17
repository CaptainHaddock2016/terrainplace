package com.example.terrainplace;

import com.example.terrainplace.command.PlaceTerrainCommand;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@Mod(TerrainPlaceMod.MODID)
public final class TerrainPlaceMod {
    public static final String MODID = "terrainplace";

    public TerrainPlaceMod() {
        // RegisterCommandsEvent fires on the game event bus.
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        PlaceTerrainCommand.register(event.getDispatcher(), event.getBuildContext());
    }
}
