package seraphim.party;

import legend.core.GameEngine;
import legend.game.saves.*;
import org.legendofdragoon.modloader.registries.Registrar;
import org.legendofdragoon.modloader.registries.RegistryDelegate;

import static legend.core.GameEngine.CONFIG;

/** Options shown on the Graphics page */
final class HDPartyConfigs {
    private static final Registrar<ConfigEntry<?>,ConfigRegistryEvent> REGISTRAR=new Registrar<>(GameEngine.REGISTRIES.config,"party_field");

    private static final RegistryDelegate<BoolConfigEntry> HD_PARTY=REGISTRAR.register("hd_party",
        ()->new BoolConfigEntry(true,ConfigStorageLocation.GLOBAL,ConfigCategory.GRAPHICS));

    private HDPartyConfigs() {}

    static void register(ConfigRegistryEvent event) {
        REGISTRAR.registryEvent(event);
    }
    static boolean hdParty() {
        return CONFIG.getConfig(HD_PARTY.get());
    }
}
