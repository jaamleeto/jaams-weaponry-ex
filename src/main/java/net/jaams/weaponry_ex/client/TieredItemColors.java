package net.jaams.weaponry_ex.client;

import net.jaams.weaponry.dyeable.IDyeableItem;
import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.TextureSection;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.registry.TieredItems;
import net.jaams.weaponry_ex.registry.TieredItems.TierEntry;

import net.minecraft.world.item.ItemStack;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid = JaamsWeaponryExMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD,
        value = Dist.CLIENT)
public class TieredItemColors {

    private TieredItemColors() {
    }

    @SubscribeEvent
    public static void registerItemColors(RegisterColorHandlersEvent.Item event) {
        for (TierEntry tier : TieredItems.entries()) {
            TierDefinition def = tier.definition();
            if (!net.jaams.weaponry_ex.registry.BaseTiers.usable(def)) {
                continue;
            }
            // Each weapon its own look: the colour of its material (layer 0) and of its handle (layer 1).
            for (int i = 0; i < tier.weapons().size() && i < tier.specs().size(); i++) {
                net.jaams.weaponry_ex.data.WeaponSpec spec = tier.specs().get(i);
                if (!tier.weapons().get(i).isPresent()) {
                    continue;
                }
                boolean theirs = def.base_mod && net.jaams.weaponry_ex.registry.BaseTiers.registeredByBase(def, spec.registryName());
                // Read on every call (the look is kept by the definition), so colours applied from the editors show,
                // and so does turning the original look of a base mod tier off or on.
                event.getItemColors().register((stack, tintIndex) -> {
                    if (theirs && def.properties.original_look) {
                        // A weapon of the base mod with its own textures, coloured as that mod colours it: only a
                        // dyeable tier's (Shinerite's) first layer takes the dye, the rest is drawn as it is.
                        // Undyed it is drawn exactly as that mod draws it (no tint at all).
                        return tintIndex == 0 && def.properties.dyeable && stack.getItem() instanceof IDyeableItem dyeable
                                && dyeable.hasColor(stack) ? dyeable.getColor(stack) : 0xFFFFFFFF;
                    }
                    TextureSection.Look look = def.look(spec);
                    boolean dyed = def.dyeable(spec) && stack.getItem() instanceof IDyeableItem dyeable
                            && dyeable.hasColor(stack);
                    boolean handleDye = "handle".equalsIgnoreCase(def.properties.dye_layer);
                    return switch (tintIndex) {
                        // A palette is not tinted, but a dye still colours it.
                        case 0 -> dyed && !handleDye && (look.tintMaterial() || look.palette() != null)
                                ? tint(stack, look.color()) : look.tintMaterial() ? look.color() : 0xFFFFFFFF;
                        case 1 -> dyed && handleDye ? tint(stack, look.layer1()) : look.layer1();
                        default -> 0xFFFFFFFF;
                    };
                }, tier.weapons().get(i).get());
            }
            if (tier.heavyIngot() != null && tier.doubleIngot() != null && tier.heavyIngot().isPresent()
                    && tier.doubleIngot().isPresent()) {
                event.getItemColors().register((stack, tintIndex) -> tintIndex > 0
                        || def.textures != null && def.textures.material(true) != null ? 0xFFFFFFFF
                        : tint(stack, def.getColor()), tier.heavyIngot().get());
                event.getItemColors().register((stack, tintIndex) -> tintIndex > 0
                        || def.textures != null && def.textures.material(false) != null ? 0xFFFFFFFF
                        : tint(stack, def.getColor()), tier.doubleIngot().get());
            }
        }
    }

    private static int tint(ItemStack stack, int defaultColor) {
        return stack.getItem() instanceof IDyeableItem dyeable ? dyeable.getColor(stack) : defaultColor;
    }
}
