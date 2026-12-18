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

    /** Last, after every other mod put its items in. */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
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
        // Jaam's Weaponry's tab in the order the Tab Editor saved.
        if (event.getTabKey().location().equals(TabLayout.TAB)) {
            List<String> layout = TabLayout.order();
            if (!layout.isEmpty()) {
                List<java.util.Map.Entry<ItemStack, net.minecraft.world.item.CreativeModeTab.TabVisibility>> entries = new ArrayList<>();
                for (java.util.Map.Entry<ItemStack, net.minecraft.world.item.CreativeModeTab.TabVisibility> entry : event.getEntries()) {
                    entries.add(java.util.Map.entry(entry.getKey(), entry.getValue()));
                }
                List<java.util.Map.Entry<ItemStack, net.minecraft.world.item.CreativeModeTab.TabVisibility>> ordered =
                        TabLayout.apply(entries, entry -> TabLayout.key(entry.getKey()), layout);
                for (var entry : entries) {
                    event.getEntries().remove(entry.getKey());
                }
                for (var entry : ordered) {
                    event.getEntries().put(entry.getKey(), entry.getValue());
                }
            }
        }
    }
}
