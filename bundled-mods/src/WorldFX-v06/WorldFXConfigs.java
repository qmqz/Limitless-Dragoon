package seraphim.world;

import legend.core.GameEngine;
import legend.game.saves.BoolConfigEntry;
import legend.game.saves.ConfigCategory;
import legend.game.saves.ConfigEntry;
import legend.game.saves.ConfigRegistryEvent;
import legend.game.saves.ConfigStorageLocation;
import org.legendofdragoon.modloader.registries.Registrar;
import org.legendofdragoon.modloader.registries.RegistryDelegate;

/** Options shown on the Graphics page. */
final class WorldFXConfigs {
    private static final Registrar<ConfigEntry<?>,ConfigRegistryEvent> REGISTRAR=new Registrar<>(GameEngine.REGISTRIES.config,"world_fx");

    static final RegistryDelegate<BoolConfigEntry> HD_WATER=REGISTRAR.register("hd_water",
        ()->new BoolConfigEntry(true,ConfigStorageLocation.CAMPAIGN,ConfigCategory.GRAPHICS));

    private WorldFXConfigs() {}

    static void register(ConfigRegistryEvent event) {
        REGISTRAR.registryEvent(event);
    }
}
