package seraphim.water;

import legend.core.GameEngine;
import legend.game.saves.*;
import org.legendofdragoon.modloader.registries.Registrar;
import org.legendofdragoon.modloader.registries.RegistryDelegate;

/** Options shown on the Graphics page. */
final class WaterFXConfigs {
    private static final Registrar<ConfigEntry<?>,ConfigRegistryEvent> REGISTRAR=new Registrar<>(GameEngine.REGISTRIES.config,"water_fx");

    static final RegistryDelegate<BoolConfigEntry> HD_TOWN_WATER=REGISTRAR.register("hd_town_water",
        ()->new BoolConfigEntry(true,ConfigStorageLocation.CAMPAIGN,ConfigCategory.GRAPHICS));

    private WaterFXConfigs() {}

    static void register(ConfigRegistryEvent event) {REGISTRAR.registryEvent(event);}
}
