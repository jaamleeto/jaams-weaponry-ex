package net.jaams.weaponry_ex.tooltip;

import net.jaams.weaponry_ex.data.HitEffect;
import net.jaams.weaponry_ex.data.HitEffectRef;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.TierHitEffects;
import net.jaams.weaponry_ex.registry.TieredItems;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class TierTooltip {

    private static final char SECTION = '§';

    private TierTooltip() {
    }

    public static void add(ItemStack stack, List<Component> tooltip) {
        TieredItems.ItemOwner owner = TieredItems.owner(stack);
        if (owner == null) {
            return;
        }
        add(owner.tier(), stack, tooltip);
    }

    public static void add(TierDefinition tier, ItemStack stack, List<Component> tooltip) {
        if (tier == null) {
            return;
        }
        List<Component> lines = new ArrayList<>();
        String weapon = TierHitEffects.weaponOf(stack);
        if (tier.tooltip != null && tier.tooltip.appliesTo(weapon, stack)) {
            lines.addAll(lines(tier, weapon, activeLanguage()));
        }
        if (!lines.isEmpty() && hasDescribableEffects(tier, stack)) {
            lines.add(Component.empty());
        }
        for (HitEffectRef ref : TierHitEffects.eligible(tier, stack)) {
            HitEffect effect = ref.effect();
            if (!effect.show_tooltip || !effect.canDescribe()) {
                continue;
            }
            int before = lines.size();
            effect.describe(lines);
            for (int i = before; i < lines.size(); i++) {
                Component line = withChance(lines.get(i), effect);
                if (effect.critical_only) {
                    line = line.copy().append(Component.translatable("jaams_weaponry_ex.on_hit.critical_only")
                            .withStyle(ChatFormatting.DARK_GRAY));
                }
                lines.set(i, line);
            }
        }
        // The other triggers, each under its own heading: critical hits, kills, and what holding it gives.
        trigger(lines, "jaams_weaponry_ex.trigger.on_crit", tier.on_crit, stack);
        trigger(lines, "jaams_weaponry_ex.trigger.on_kill", tier.on_kill, stack);
        held(lines, tier, stack);
        use(lines, tier, stack);
        if (lines.isEmpty()) {
            return;
        }
        tooltip.add(Component.empty());
        tooltip.addAll(lines);
    }

    private static void trigger(List<Component> lines, String heading, net.jaams.weaponry_ex.data.OnHit trigger,
            ItemStack stack) {
        List<Component> own = new ArrayList<>();
        for (HitEffectRef ref : TierHitEffects.eligible(trigger, stack)) {
            HitEffect effect = ref.effect();
            if (!effect.show_tooltip || !effect.canDescribe()) {
                continue;
            }
            int before = own.size();
            effect.describe(own);
            for (int i = before; i < own.size(); i++) {
                own.set(i, Component.literal(" ").append(withChance(own.get(i), effect)));
            }
        }
        if (!own.isEmpty()) {
            lines.add(Component.translatable(heading).withStyle(net.minecraft.ChatFormatting.GRAY));
            lines.addAll(own);
        }
    }

    /** The right click: "Right click: Dash (3 s)", "Sneak + right click: ..." */
    private static void use(List<Component> lines, TierDefinition tier, ItemStack stack) {
        net.jaams.weaponry_ex.data.UseAbility use = tier.on_use;
        if (use == null || !use.show_tooltip || !use.applies(TierHitEffects.weaponOf(stack), stack)) {
            return;
        }
        String seconds = use.cooldown % 20 == 0 ? String.valueOf(use.cooldown / 20)
                : String.format(java.util.Locale.ROOT, "%.1f", use.cooldown / 20.0F);
        lines.add(Component.translatable(use.sneak ? "jaams_weaponry_ex.on_use.sneak" : "jaams_weaponry_ex.on_use.click")
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal(" ").append(Component.translatable("jaams_weaponry_ex.on_use.line",
                Component.translatable("jaams_weaponry_ex.ability." + use.kind()), seconds)
                .withStyle(ChatFormatting.DARK_GREEN)));
    }

    private static void held(List<Component> lines, TierDefinition tier, ItemStack stack) {
        if (tier.while_held == null || tier.while_held.isEmpty()) {
            return;
        }
        String weapon = TierHitEffects.weaponOf(stack);
        List<Component> own = new ArrayList<>();
        for (net.jaams.weaponry_ex.data.HeldEffect held : tier.while_held) {
            if (held == null || !held.enabled || !held.show_tooltip || !held.applies(weapon, stack)) {
                continue;
            }
            net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(
                    held.effect == null ? "" : held.effect.trim());
            net.minecraft.world.effect.MobEffect effect = id == null ? null
                    : net.minecraftforge.registries.ForgeRegistries.MOB_EFFECTS.getValue(id);
            if (effect == null) {
                continue;
            }
            net.minecraft.network.chat.MutableComponent name = effect.getDisplayName().copy();
            if (held.amplifier > 0) {
                name.append(" ").append(Component.translatable("enchantment.level." + (held.amplifier + 1)));
            }
            own.add(Component.literal(" ").append(name.withStyle(effect.isBeneficial()
                    ? net.minecraft.ChatFormatting.BLUE : net.minecraft.ChatFormatting.RED)));
        }
        if (!own.isEmpty()) {
            lines.add(Component.translatable("jaams_weaponry_ex.trigger.while_held").withStyle(net.minecraft.ChatFormatting.GRAY));
            lines.addAll(own);
        }
    }

    public static boolean isTranslationKey(String line) {
        if (line == null) {
            return false;
        }
        String value = line.trim();
        if (value.isEmpty() || value.indexOf('&') >= 0 || value.indexOf(SECTION) >= 0) {
            return false;
        }
        int colon = value.indexOf(':');
        if (colon < 1) {
            return false;
        }
        if (!value.substring(0, colon).matches("[a-z0-9_.-]+")) {
            return false;
        }
        String path = value.substring(colon + 1);
        return !path.isEmpty() && path.matches("[a-z0-9_./-]+");
    }

    private static Component withChance(Component line, HitEffect effect) {
        if (effect.clampChance() >= 1.0F) {
            return line;
        }
        String key;
        if (effect.at_max_strength && !effect.below_max_strength) {
            key = "jaams_weaponry_ex.on_hit.chance_max_strength";
        } else if (!effect.at_max_strength && effect.below_max_strength) {
            key = "jaams_weaponry_ex.on_hit.chance_below_max_strength";
        } else {
            key = "jaams_weaponry_ex.on_hit.chance";
        }
        return line.copy().append(Component.translatable(key, effect.percentText()));
    }

    private static boolean hasDescribableEffects(TierDefinition tier, ItemStack stack) {
        for (HitEffectRef ref : TierHitEffects.eligible(tier, stack)) {
            HitEffect effect = ref.effect();
            if (effect.show_tooltip && effect.canDescribe()) {
                return true;
            }
        }
        return false;
    }

    public static List<Component> arguments(TierDefinition tier) {
        List<Component> arguments = new ArrayList<>();
        arguments.add(Component.literal(tier.displayNameFor(activeLanguage())));
        arguments.add(Component.literal(tier.id));
        arguments.add(Component.literal(tier.materialWord()));
        return arguments;
    }

    public static String fill(String line, TierDefinition tier) {
        return line.replace("%tier%", tier.displayNameFor(activeLanguage()))
                .replace("%id%", tier.id)
                .replace("%material%", tier.materialWord());
    }

    /** The tooltip lines a weapon shows in a language, drawn (the editors show them the same way). */
    public static List<Component> lines(TierDefinition tier, @javax.annotation.Nullable String weapon,
            @javax.annotation.Nullable String language) {
        List<Component> out = new ArrayList<>();
        if (tier.tooltip == null) {
            return out;
        }
        for (String line : tier.tooltip.linesFor(weapon, language)) {
            if (line != null && !line.isBlank()) {
                out.add(render(line, tier));
            }
        }
        return out;
    }

    /** The colour the lines start in: the tooltip's own, else the tier's. */
    private static int lineColor(TierDefinition tier) {
        String own = tier.tooltip == null ? null : tier.tooltip.color;
        if (own != null && !own.isBlank()) {
            try {
                String hex = own.trim().startsWith("#") ? own.trim().substring(1) : own.trim();
                return 0xFF000000 | (int) Long.parseLong(hex, 16);
            } catch (NumberFormatException ignored) {
                // Checked by the validator: the tier's colour then.
            }
        }
        return tier.getColor();
    }

    public static MutableComponent render(String line, TierDefinition tier) {
        int color = lineColor(tier);
        if (isTranslationKey(line)) {
            String key = line.trim();
            String fromTier = translated(tier, key);
            if (fromTier != null) {
                return styled(fill(fromTier, tier), color);
            }
            List<Component> arguments = arguments(tier);
            return Component.translatable(key, arguments.get(0), arguments.get(1), arguments.get(2))
                    .setStyle(Style.EMPTY.withColor(color & 0xFFFFFF));
        }
        return styled(fill(line, tier), color);
    }

    public static String translated(TierDefinition tier, String key) {
        if (tier.tooltip_translations == null) {
            return null;
        }
        Map<String, String> byLang = tier.tooltip_translations.get(key);
        if (byLang == null || byLang.isEmpty()) {
            return null;
        }
        String active = activeLanguage();
        String value = active == null ? null : byLang.get(active);
        if (value == null) {
            value = byLang.get("en_us");
        }
        return value;
    }

    /** The language the game shows (only a client has one; the class that reads it is never loaded on a server). */
    @javax.annotation.Nullable
    private static String activeLanguage() {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return null;
        }
        return net.jaams.weaponry_ex.client.ClientLanguage.code();
    }

    public static MutableComponent styled(String line, int argb) {
        MutableComponent result = Component.empty();
        Style style = Style.EMPTY.withColor(argb & 0xFFFFFF);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (i + 1 < line.length() && (c == '&' || c == SECTION)) {
                ChatFormatting formatting = ChatFormatting.getByCode(line.charAt(i + 1));
                if (formatting != null) {
                    flush(result, text, style);
                    if (formatting == ChatFormatting.RESET) {
                        style = Style.EMPTY.withColor(argb & 0xFFFFFF);
                    } else if (formatting.isColor()) {
                        style = style.withColor(formatting);
                    } else if (formatting.isFormat()) {
                        style = style.applyLegacyFormat(formatting);
                    }
                    i++;
                    continue;
                }
            }
            text.append(c);
        }
        flush(result, text, style);
        return result;
    }

    private static void flush(MutableComponent result, StringBuilder text, Style style) {
        if (text.isEmpty()) {
            return;
        }
        result.append(Component.literal(text.toString()).setStyle(style));
        text.setLength(0);
    }
}
