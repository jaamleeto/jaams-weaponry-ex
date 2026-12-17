package net.jaams.weaponry_ex.client;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.network.TierSync;

import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Says in the chat, once the player is in, which tiers have other values on the server (see {@link TierSync}). */
@Mod.EventBusSubscriber(modid = JaamsWeaponryExMod.MODID, value = Dist.CLIENT)
public final class TierSyncNotice {

    private TierSyncNotice() {
    }

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        Component message = TierSync.takePending();
        if (message != null) {
            event.getPlayer().displayClientMessage(message, false);
        }
    }
}
