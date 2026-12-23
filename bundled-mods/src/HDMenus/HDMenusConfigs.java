package seraphim.hdmenus;

import legend.core.GameEngine;
import legend.game.saves.*;
import org.legendofdragoon.modloader.registries.Registrar;
import org.legendofdragoon.modloader.registries.RegistryDelegate;

import static legend.core.GameEngine.CONFIG;

/** Options shown on the Graphics page. Global, because the load screen is shown before a save is chosen. */
final class HDMenusConfigs {
    private static final Registrar<ConfigEntry<?>,ConfigRegistryEvent> REGISTRAR=new Registrar<>(GameEngine.REGISTRIES.config,"hd_menus");

    private static final RegistryDelegate<BoolConfigEntry> HD_PORTRAITS=REGISTRAR.register("hd_portraits",
        ()->new BoolConfigEntry(true,ConfigStorageLocation.GLOBAL,ConfigCategory.GRAPHICS));

    private HDMenusConfigs() {}

    static void register(ConfigRegistryEvent event) {
        REGISTRAR.registryEvent(event);
    }
    static boolean hdPortraits() {
        // A frame can still be waiting when a campaign without this mod is opened
        return HD_PORTRAITS.isValid() && CONFIG.getConfig(HD_PORTRAITS.get());
    }
}
