package net.jaams.weaponry_ex.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.registry.TieredItems;
import net.jaams.weaponry_ex.registry.TieredItems.TierEntry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.SetItemDamageFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * The triggers beyond a plain hit, all read from the definitions while the game runs:
 * <ul>
 * <li>{@code on_crit}: a critical hit, as the game (and any mod changing it) decided, marks the attacker; the hit that
 * follows in the same tick applies the effects (see {@link TierHitEffects#apply});</li>
 * <li>{@code on_kill}: the effects with the dead mob as target (around it: chain, spread, lightning...; lifesteal heals
 * the killer);</li>
 * <li>{@code while_held}: effects on the player holding the weapon, renewed every second;</li>
 * <li>{@code spawn}: mobs that spawn with a weapon of the tier in the hand;</li>
 * <li>{@code loot}: weapons added to loot tables, when they load (and on each /reload).</li>
 * </ul>
 */
public final class TierTriggers {

    /** Who scored a critical hit, and in which game tick. */
    private static final Map<UUID, Long> CRITICALS = new ConcurrentHashMap<>();

    private TierTriggers() {
    }

    // --------------------------------------------------------------------------------------------
    // Critical hits
    // --------------------------------------------------------------------------------------------

    /** Last of all: the result other mods left is the one that counts. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCritical(CriticalHitEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide()) {
            return;
        }
        boolean critical = event.getResult() == Event.Result.ALLOW
                || event.getResult() == Event.Result.DEFAULT && event.isVanillaCritical();
        if (critical) {
            CRITICALS.put(player.getUUID(), player.level().getGameTime());
        } else {
            CRITICALS.remove(player.getUUID());
        }
    }

    /** Whether the attacker scored a critical hit in this tick (the mark is used once). */
    public static boolean wasCritical(@Nullable LivingEntity attacker) {
        if (attacker == null) {
            return false;
        }
        Long tick = CRITICALS.remove(attacker.getUUID());
        return tick != null && tick == attacker.level().getGameTime();
    }

    // --------------------------------------------------------------------------------------------
    // Kills
    // --------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide()) {
            return;
        }
        Entity source = event.getSource().getEntity();
        if (!(source instanceof LivingEntity killer) || event.getSource().getDirectEntity() != killer) {
            return;
        }
        ItemStack stack = killer.getMainHandItem();
        TieredItems.ItemOwner owner = TieredItems.owner(stack);
        if (owner == null || owner.spec() == null) {
            return;
        }
        TierHitEffects.apply(owner.tier().on_kill, dead, killer, stack);
        if (owner.tier().fx != null && owner.tier().fx.kill_sound != null) {
            owner.tier().fx.kill_sound.play(dead);
        }
    }

    // --------------------------------------------------------------------------------------------
    // While held
    // --------------------------------------------------------------------------------------------

    /** What each player had in the main hand on the last tick, for the equip sound. */
    private static final Map<UUID, Item> LAST_HELD = new ConcurrentHashMap<>();

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide()) {
            return;
        }
        equip(event.player);
        if (event.player.tickCount % 20 != 0) {
            return;
        }
        held(event.player, event.player.getMainHandItem(), true);
        held(event.player, event.player.getOffhandItem(), false);
    }

    /** The equip sound, when a weapon of a tier that has one is taken in the main hand. */
    private static void equip(Player player) {
        ItemStack stack = player.getMainHandItem();
        Item now = stack.getItem();
        Item before = LAST_HELD.put(player.getUUID(), now);
        if (before == null || before == now) {
            return;
        }
        TieredItems.ItemOwner owner = TieredItems.owner(stack);
        if (owner != null && owner.spec() != null && owner.tier().fx != null && owner.tier().fx.equip_sound != null) {
            owner.tier().fx.equip_sound.play(player);
        }
    }

    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_HELD.remove(event.getEntity().getUUID());
    }

    private static void held(Player player, ItemStack stack, boolean mainHand) {
        TieredItems.ItemOwner owner = TieredItems.owner(stack);
        if (owner == null || owner.spec() == null || owner.tier().while_held == null) {
            return;
        }
        for (HeldEffect held : owner.tier().while_held) {
            if (held == null || !held.enabled || !held.inHand(mainHand) || !held.applies(owner.spec().name(), stack)) {
                continue;
            }
            ResourceLocation id = ResourceLocation.tryParse(held.effect == null ? "" : held.effect.trim());
            MobEffect effect = id == null ? null : ForgeRegistries.MOB_EFFECTS.getValue(id);
            if (effect == null) {
                continue;
            }
            // Renewed every second, a little longer than that so it never blinks off; night vision longer, as its
            // screen flickers in its last ten seconds.
            int duration = effect == MobEffects.NIGHT_VISION ? 260 : 60;
            player.addEffect(new MobEffectInstance(effect, duration, Math.max(0, held.amplifier), true, held.particles,
                    held.icon));
        }
    }

    // --------------------------------------------------------------------------------------------
    // Mobs
    // --------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk() || !(event.getEntity() instanceof Mob mob)
                || !mob.getMainHandItem().isEmpty()) {
            return;
        }
        for (TierEntry entry : TieredItems.entries()) {
            List<SpawnRule> rules = entry.definition().spawn;
            if (rules == null) {
                continue;
            }
            for (SpawnRule rule : rules) {
                if (rule == null || !rule.enabled || !matches(mob.getType(), rule.entities)
                        || mob.getRandom().nextFloat() >= rule.chance) {
                    continue;
                }
                List<Item> items = weapons(entry, rule.weapons);
                if (items.isEmpty()) {
                    continue;
                }
                mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(items.get(mob.getRandom().nextInt(items.size()))));
                mob.setDropChance(EquipmentSlot.MAINHAND, Math.max(0.0F, Math.min(1.0F, rule.drop_chance)));
                return;
            }
        }
    }

    /** "minecraft:zombie", "#minecraft:skeletons" or "*". */
    private static boolean matches(EntityType<?> type, List<String> entities) {
        if (entities == null) {
            return false;
        }
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(type);
        for (String entry : entities) {
            String value = entry == null ? "" : entry.trim().toLowerCase(Locale.ROOT);
            if (value.equals("*")) {
                return true;
            }
            if (value.startsWith("#")) {
                ResourceLocation tag = ResourceLocation.tryParse(value.substring(1));
                if (tag != null && type.is(TagKey.create(Registries.ENTITY_TYPE, tag))) {
                    return true;
                }
            } else if (id != null && id.toString().equals(value.contains(":") ? value : "minecraft:" + value)) {
                return true;
            }
        }
        return false;
    }

    /** The weapons of a tier a rule names ("*" for all of them). */
    private static List<Item> weapons(TierEntry entry, List<String> names) {
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < entry.weapons().size() && i < entry.specs().size(); i++) {
            WeaponSpec spec = entry.specs().get(i);
            if (names == null || names.isEmpty() || names.contains("*") || names.contains(spec.name())
                    || names.contains(spec.registryName())) {
                RegistryObject<Item> item = entry.weapons().get(i);
                if (item.isPresent()) {
                    out.add(item.get());
                }
            }
        }
        return out;
    }

    // --------------------------------------------------------------------------------------------
    // Loot
    // --------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLootTable(LootTableLoadEvent event) {
        String table = event.getName().toString();
        for (TierEntry entry : TieredItems.entries()) {
            List<LootRule> rules = entry.definition().loot;
            if (rules == null) {
                continue;
            }
            for (int r = 0; r < rules.size(); r++) {
                LootRule rule = rules.get(r);
                if (rule == null || !rule.enabled || rule.tables == null || !rule.tables.contains(table)) {
                    continue;
                }
                List<Item> items = weapons(entry, rule.weapons);
                if (items.isEmpty()) {
                    continue;
                }
                LootPool.Builder pool = LootPool.lootPool()
                        .name(JaamsWeaponryExMod.MODID + "_" + entry.definition().id + "_" + r)
                        .setRolls(ConstantValue.exactly(1.0F))
                        .when(LootItemRandomChanceCondition.randomChance(Math.max(0.0F, Math.min(1.0F, rule.chance))));
                float worstLeft = 1.0F - Math.max(0.0F, Math.min(1.0F, Math.max(rule.damage_min, rule.damage_max)));
                float bestLeft = 1.0F - Math.max(0.0F, Math.min(1.0F, Math.min(rule.damage_min, rule.damage_max)));
                for (Item item : items) {
                    net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer.Builder<?> loot =
                            LootItem.lootTableItem(item);
                    if (worstLeft < 1.0F) {
                        // What is left of its durability, between the two.
                        loot.apply(SetItemDamageFunction.setDamage(UniformGenerator.between(worstLeft, bestLeft)));
                    }
                    pool.add(loot);
                }
                event.getTable().addPool(pool.build());
            }
        }
    }
}
