package net.jaams.weaponry_ex.client;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.registry.TieredItems;
import net.jaams.weaponry_ex.registry.TieredItems.TierEntry;

import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = JaamsWeaponryExMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TieredItemProperties {

    private static final String SLINGSHOT = "slingshot";

    private static final float SLINGSHOT_FULL_DRAW = 20.0f;

    private TieredItemProperties() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            for (TierEntry tier : TieredItems.entries()) {
                for (int i = 0; i < tier.specs().size(); i++) {
                    if (SLINGSHOT.equals(tier.specs().get(i).name())) {
                        makeSlingshot(tier.weapons().get(i).get());
                    }
                    if (tier.specs().get(i).bow()) {
                        makeBow(tier.weapons().get(i).get());
                    } else if (tier.specs().get(i).crossbow()) {
                        makeCrossbow(tier.weapons().get(i).get());
                    }
                }
            }
        });
    }

    /** As the vanilla bow: how far it is drawn, and whether it is. */
    private static void makeBow(Item item) {
        ItemProperties.register(item, ResourceLocation.parse("pull"), (stack, level, living, seed) ->
                living == null || living.getUseItem() != stack ? 0.0F
                        : (stack.getUseDuration() - living.getUseItemRemainingTicks()) / 20.0F);
        ItemProperties.register(item, ResourceLocation.parse("pulling"), (stack, level, living, seed) ->
                living != null && living.isUsingItem() && living.getUseItem() == stack ? 1.0F : 0.0F);
    }

    /** As the vanilla crossbow: loading, loaded, loaded with a firework. */
    private static void makeCrossbow(Item item) {
        ItemProperties.register(item, ResourceLocation.parse("pull"), (stack, level, living, seed) ->
                living == null || net.minecraft.world.item.CrossbowItem.isCharged(stack) ? 0.0F
                        : (stack.getUseDuration() - living.getUseItemRemainingTicks())
                                / (float) net.minecraft.world.item.CrossbowItem.getChargeDuration(stack));
        ItemProperties.register(item, ResourceLocation.parse("pulling"), (stack, level, living, seed) ->
                living != null && living.isUsingItem() && living.getUseItem() == stack
                        && !net.minecraft.world.item.CrossbowItem.isCharged(stack) ? 1.0F : 0.0F);
        ItemProperties.register(item, ResourceLocation.parse("charged"), (stack, level, living, seed) ->
                net.minecraft.world.item.CrossbowItem.isCharged(stack) ? 1.0F : 0.0F);
        ItemProperties.register(item, ResourceLocation.parse("firework"), (stack, level, living, seed) ->
                net.minecraft.world.item.CrossbowItem.isCharged(stack)
                        && net.minecraft.world.item.CrossbowItem.containsChargedProjectile(stack, net.minecraft.world.item.Items.FIREWORK_ROCKET)
                        ? 1.0F : 0.0F);
    }

    private static void makeSlingshot(Item item) {
        ItemProperties.register(item, ResourceLocation.parse("pull"),
                (stack, level, living, seed) -> {
                    if (living == null || living.getUseItem() != stack) {
                        return 0.0F;
                    }
                    return (float) (stack.getUseDuration() - living.getUseItemRemainingTicks())
                            / SLINGSHOT_FULL_DRAW;
                });
        ItemProperties.register(item, ResourceLocation.parse("pulling"),
                (stack, level, living, seed) ->
                        living != null && living.isUsingItem() && living.getUseItem() == stack
                                ? 1.0F : 0.0F);
    }
}
