package net.jaams.weaponry_ex.client;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.network.TierSync;

import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Uses the server's values once the player is in, and this game's own again when it leaves (see {@link TierSync} and
 * {@link TierSyncClient}).
 */
@Mod.EventBusSubscriber(modid = JaamsWeaponryExMod.MODID, value = Dist.CLIENT)
public final class TierSyncNotice {

    private TierSyncNotice() {
    }

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        Component message = TierSyncClient.useServer(TierSync.takePending(), false);
        if (message != null) {
            event.getPlayer().displayClientMessage(message, false);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        TierSync.takePending();
        TierSyncClient.restore();
    }
}
