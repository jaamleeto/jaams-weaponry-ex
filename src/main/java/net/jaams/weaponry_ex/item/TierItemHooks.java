package net.jaams.weaponry_ex.item;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;

import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.AttributeEntry;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.WeaponSpec;
import net.jaams.weaponry_ex.data.WeaponStats;
import net.jaams.weaponry_ex.registry.TieredItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * What every weapon of a definition reads from it while the game runs, so a change applied from the editors is used at
 * once: its attack damage and speed of its own ({@code weapon_stats}), the extra attributes, its enchantability and
 * its glint. The attribute maps are kept until {@link #changed()} (the definitions were applied again).
 */
public final class TierItemHooks {

    /** The modifiers of attack damage and speed every item uses (Item.BASE_ATTACK_DAMAGE_UUID and _SPEED_). */
    private static final UUID BASE_DAMAGE = UUID.fromString("CB3F55D3-645C-4F38-A497-9C13A33DB5CF");
    private static final UUID BASE_SPEED = UUID.fromString("FA233E1C-4180-4865-B01B-BCCE9785ACA3");

    private static final AtomicInteger GENERATION = new AtomicInteger();
    private static final Map<Item, EnumMap<EquipmentSlot, Multimap<Attribute, AttributeModifier>>> CACHE =
            new WeakHashMap<>();
    private static int cachedGeneration = -1;

    private TierItemHooks() {
    }

    /** The definitions changed while the game runs: what was worked out from them is made again. */
    public static void changed() {
        GENERATION.incrementAndGet();
    }

    @Nullable
    private static WeaponSpec specOf(Item item) {
        TieredItems.ItemOwner owner = TieredItems.owner(new ItemStack(item));
        return owner == null ? null : owner.spec();
    }

    /**
     * The item's attributes: those it was made with, its own attack damage and speed in place of them when the
     * definition gives them, and the extra attributes of the definition and of the weapon.
     */
    public static synchronized Multimap<Attribute, AttributeModifier> attributes(TierDefinition def, Item item,
            EquipmentSlot slot, Multimap<Attribute, AttributeModifier> base) {
        if (cachedGeneration != GENERATION.get()) {
            CACHE.clear();
            cachedGeneration = GENERATION.get();
        }
        return CACHE.computeIfAbsent(item, key -> new EnumMap<>(EquipmentSlot.class))
                .computeIfAbsent(slot, key -> build(def, item, slot, base));
    }

    private static Multimap<Attribute, AttributeModifier> build(TierDefinition def, Item item, EquipmentSlot slot,
            Multimap<Attribute, AttributeModifier> base) {
        WeaponSpec spec = specOf(item);
        if (def == null || spec == null) {
            return base;
        }
        WeaponStats stats = def.stats(spec);
        boolean ownDamage = slot == EquipmentSlot.MAINHAND && stats.attack_damage != null;
        boolean ownSpeed = slot == EquipmentSlot.MAINHAND && stats.attack_speed != null;
        ImmutableMultimap.Builder<Attribute, AttributeModifier> out = ImmutableMultimap.builder();
        base.forEach((attribute, modifier) -> {
            boolean replaced = ownDamage && attribute == Attributes.ATTACK_DAMAGE && BASE_DAMAGE.equals(modifier.getId())
                    || ownSpeed && attribute == Attributes.ATTACK_SPEED && BASE_SPEED.equals(modifier.getId());
            if (!replaced) {
                out.put(attribute, modifier);
            }
        });
        // The tooltip adds the player's own 1 damage and 4 speed: the modifier is what is left of the number given.
        if (ownDamage) {
            out.put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_DAMAGE, "Item modifier",
                    stats.attack_damage - 1.0D, AttributeModifier.Operation.ADDITION));
        }
        if (ownSpeed) {
            out.put(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_SPEED, "Item modifier",
                    stats.attack_speed - 4.0D, AttributeModifier.Operation.ADDITION));
        }
        add(out, def.attributes, def, spec, slot, "tier");
        add(out, stats.attributes, def, spec, slot, "weapon");
        return out.build();
    }

    private static void add(ImmutableMultimap.Builder<Attribute, AttributeModifier> out, @Nullable List<AttributeEntry> entries,
            TierDefinition def, WeaponSpec spec, EquipmentSlot slot, String scope) {
        if (entries == null) {
            return;
        }
        for (int i = 0; i < entries.size(); i++) {
            AttributeEntry entry = entries.get(i);
            if (entry == null || entry.attribute == null || entry.slot() != slot || entry.operation() == null) {
                continue;
            }
            ResourceLocation id = ResourceLocation.tryParse(entry.attribute.trim().toLowerCase(Locale.ROOT));
            Attribute attribute = id == null ? null : ForgeRegistries.ATTRIBUTES.getValue(id);
            if (attribute == null) {
                JaamsWeaponryExMod.LOGGER.warn("'{}': attribute '{}' does not exist, it is left out", def.id,
                        entry.attribute);
                continue;
            }
            // The same id every time for the same entry, so the game swaps it rather than stacking it.
            String key = JaamsWeaponryExMod.MODID + ":" + def.id + ":" + spec.name() + ":" + scope + ":" + i;
            UUID uuid = UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
            out.put(attribute, new AttributeModifier(uuid, "Jaam's Weaponry Extended", entry.amount, entry.operation()));
        }
    }

    /** The enchantability: the weapon's own, else the tier's plus what the kind of weapon adds. */
    public static int enchantability(TierDefinition def, Item item, int made) {
        WeaponSpec spec = specOf(item);
        if (def == null || spec == null) {
            return made;
        }
        Integer own = def.stats(spec).enchantability;
        return own != null ? own : def.properties.enchantability + spec.enchantOffset();
    }

    /** The glint: as the game decides it ("default"), always or never. */
    public static boolean foil(TierDefinition def, boolean vanilla) {
        String glint = def == null || def.properties.glint == null ? "default"
                : def.properties.glint.trim().toLowerCase(Locale.ROOT);
        return switch (glint) {
            case "always" -> true;
            case "never" -> false;
            default -> vanilla;
        };
    }

    /** The name with the definition's own colour ("properties.name_color") and style, else as the game makes it. */
    public static net.minecraft.network.chat.Component name(TierDefinition def, net.minecraft.network.chat.Component made) {
        if (def == null || def.properties == null) {
            return made;
        }
        String color = def.properties.name_color;
        String style = def.properties.name_style;
        boolean hasColor = color != null && !color.isBlank();
        if (!hasColor && (style == null || style.isBlank())) {
            return made;
        }
        net.minecraft.network.chat.Style out = net.minecraft.network.chat.Style.EMPTY;
        if (hasColor) {
            out = out.withColor(net.jaams.weaponry_ex.data.TierProperties.parseColor(color) & 0xFFFFFF);
        }
        if (style != null) {
            for (String part : style.toLowerCase(Locale.ROOT).split("[,\\s]+")) {
                switch (part) {
                    case "bold" -> out = out.withBold(true);
                    case "italic" -> out = out.withItalic(true);
                    case "underline", "underlined" -> out = out.withUnderlined(true);
                    case "strikethrough" -> out = out.withStrikethrough(true);
                    case "obfuscated" -> out = out.withObfuscated(true);
                    default -> {
                    }
                }
            }
        }
        return made.copy().withStyle(out);
    }

    /** The rarity of the definition now; an enchanted item one step up, as the game does it. */
    public static net.minecraft.world.item.Rarity rarity(TierDefinition def, ItemStack stack,
            net.minecraft.world.item.Rarity made) {
        if (def == null || def.properties == null) {
            return made;
        }
        net.minecraft.world.item.Rarity rarity = def.getRarity();
        if (!stack.isEnchanted()) {
            return rarity;
        }
        return switch (rarity) {
            case COMMON, UNCOMMON -> net.minecraft.world.item.Rarity.RARE;
            case RARE -> net.minecraft.world.item.Rarity.EPIC;
            default -> rarity;
        };
    }
}
