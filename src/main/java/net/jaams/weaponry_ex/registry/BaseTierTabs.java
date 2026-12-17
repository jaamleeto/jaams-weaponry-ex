package net.jaams.weaponry_ex.registry;

import java.util.ArrayList;
import java.util.List;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.WeaponSpec;
import net.jaams.weaponry_ex.loader.TierLoader;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** The weapons a base mod tier leaves out are taken out of every creative tab (they still exist, for old worlds). */
@Mod.EventBusSubscriber(modid = JaamsWeaponryExMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BaseTierTabs {

    private BaseTierTabs() {
    }

    @SubscribeEvent
    public static void onTabContents(BuildCreativeModeTabContentsEvent event) {
        List<ItemStack> hidden = new ArrayList<>();
        for (ResourceLocation id : BaseTiers.hiddenIds()) {
            Item item = ForgeRegistries.ITEMS.getValue(id);
            if (item != null) {
                hidden.add(new ItemStack(item));
            }
        }
        for (ItemStack stack : hidden) {
            event.getEntries().remove(stack);
        }
    }
}
