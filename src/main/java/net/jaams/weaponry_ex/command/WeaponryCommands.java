package net.jaams.weaponry_ex.command;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.HotFields;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.WeaponSpec;
import net.jaams.weaponry_ex.diag.TierIssue;
import net.jaams.weaponry_ex.diag.TierReport;
import net.jaams.weaponry_ex.diag.TierValidator;
import net.jaams.weaponry_ex.item.TierItemHooks;
import net.jaams.weaponry_ex.loader.TierLoader;
import net.jaams.weaponry_ex.registry.TieredItems;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles;
import net.jaams.weaponry_ex.screen.data.DefinitionPacks;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.registries.RegistryObject;

/**
 * {@code /jaams weaponry ex ...}: the definitions from the chat or a server console, where there is no config screen.
 *
 * <pre>
 * /jaams weaponry ex list                               the tiers and their weapons (everyone)
 * /jaams weaponry ex info &lt;tier&gt;                         a tier's numbers, effects and ability (everyone)
 * /jaams weaponry ex reload                             reads the files again and applies what needs no restart
 * /jaams weaponry ex validate [tier]                    the problems of the files
 * /jaams weaponry ex give &lt;players&gt; &lt;tier&gt; &lt;weapon&gt; [count]
 * /jaams weaponry ex export &lt;tier&gt;                       a zip with the file and its textures
 * </pre>
 *
 * The last four need permission level 2 (operators, cheats on).
 */
public final class WeaponryCommands {

    private static final DynamicCommandExceptionType UNKNOWN_TIER = new DynamicCommandExceptionType(
            id -> Component.translatable("commands.jaams_weaponry_ex.unknown_tier", id));
    private static final DynamicCommandExceptionType UNKNOWN_WEAPON = new DynamicCommandExceptionType(
            name -> Component.translatable("commands.jaams_weaponry_ex.unknown_weapon", name));
    private static final int MAX_ISSUES = 12;

    private static final SuggestionProvider<CommandSourceStack> TIERS = (context, builder) ->
            SharedSuggestionProvider.suggest(TieredItems.getTierEntries().keySet(), builder);

    /** The weapons of the tier typed before (all weapon names when it is not known yet). */
    private static final SuggestionProvider<CommandSourceStack> WEAPONS = (context, builder) -> {
        TieredItems.TierEntry entry;
        try {
            entry = TieredItems.getTierEntries().get(StringArgumentType.getString(context, "tier"));
        } catch (IllegalArgumentException e) {
            entry = null;
        }
        List<String> names = new ArrayList<>();
        if (entry != null) {
            entry.specs().forEach(spec -> names.add(spec.name()));
        } else {
            WeaponSpec.WEAPONS.forEach(spec -> names.add(spec.name()));
        }
        return SharedSuggestionProvider.suggest(names, builder);
    };

    private WeaponryCommands() {
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> ex = Commands.literal("ex")
                .executes(WeaponryCommands::help)
                .then(Commands.literal("list").executes(WeaponryCommands::list))
                .then(Commands.literal("info")
                        .then(Commands.argument("tier", StringArgumentType.word()).suggests(TIERS)
                                .executes(context -> info(context, StringArgumentType.getString(context, "tier")))))
                .then(Commands.literal("reload").requires(source -> source.hasPermission(2))
                        .executes(WeaponryCommands::reload))
                .then(Commands.literal("validate").requires(source -> source.hasPermission(2))
                        .executes(context -> validate(context, null))
                        .then(Commands.argument("tier", StringArgumentType.word()).suggests(TIERS)
                                .executes(context -> validate(context, StringArgumentType.getString(context, "tier")))))
                .then(Commands.literal("give").requires(source -> source.hasPermission(2))
                        .then(Commands.argument("players", EntityArgument.players())
                                .then(Commands.argument("tier", StringArgumentType.word()).suggests(TIERS)
                                        .then(Commands.argument("weapon", StringArgumentType.word()).suggests(WEAPONS)
                                                .executes(context -> give(context, 1))
                                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                                                        .executes(context -> give(context,
                                                                IntegerArgumentType.getInteger(context, "count"))))))))
                .then(Commands.literal("export").requires(source -> source.hasPermission(2))
                        .then(Commands.argument("tier", StringArgumentType.word()).suggests(TIERS)
                                .executes(context -> export(context, StringArgumentType.getString(context, "tier")))));
        // "/jaams" and "/jaams weaponry" may be registered by the other Jaam's mods too: Brigadier merges them.
        dispatcher.register(Commands.literal("jaams").then(Commands.literal("weaponry").then(ex)));
    }

    // --------------------------------------------------------------------------------------------
    // Everyone
    // --------------------------------------------------------------------------------------------

    private static int help(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        source.sendSuccess(() -> Component.translatable("commands.jaams_weaponry_ex.help.title").withStyle(ChatFormatting.GOLD), false);
        for (String sub : List.of("list", "info", "reload", "validate", "give", "export")) {
            String usage = "/jaams weaponry ex " + sub;
            source.sendSuccess(() -> Component.literal(" " + usage).withStyle(Style.EMPTY.withColor(ChatFormatting.YELLOW)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, usage + " ")))
                    .append(Component.literal(" - ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.translatable("commands.jaams_weaponry_ex.help." + sub).withStyle(ChatFormatting.GRAY)), false);
        }
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        Collection<TieredItems.TierEntry> entries = TieredItems.getTierEntries().values();
        source.sendSuccess(() -> Component.translatable("commands.jaams_weaponry_ex.list", entries.size())
                .withStyle(ChatFormatting.GOLD), false);
        for (TieredItems.TierEntry entry : entries) {
            TierDefinition def = entry.definition();
            source.sendSuccess(() -> Component.literal(" ■ ").withStyle(Style.EMPTY.withColor(def.getColor() & 0xFFFFFF))
                    .append(tierLink(def))
                    .append(Component.literal(" (" + def.id + ") ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.translatable("commands.jaams_weaponry_ex.list.weapons", entry.weapons().size())
                            .withStyle(ChatFormatting.GRAY)), false);
        }
        return entries.size();
    }

    /** The tier's name, clicking it shows its info. */
    private static MutableComponent tierLink(TierDefinition def) {
        String name = def.display_name == null || def.display_name.isBlank() ? def.id : def.display_name;
        return Component.literal(name).withStyle(Style.EMPTY.withColor(ChatFormatting.WHITE)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/jaams weaponry ex info " + def.id))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        Component.translatable("commands.jaams_weaponry_ex.list.click"))));
    }

    private static int info(CommandContext<CommandSourceStack> context, String id) throws CommandSyntaxException {
        TieredItems.TierEntry entry = entry(id);
        TierDefinition def = entry.definition();
        CommandSourceStack source = context.getSource();
        source.sendSuccess(() -> Component.literal(def.display_name == null ? def.id : def.display_name)
                .withStyle(Style.EMPTY.withColor(def.getColor() & 0xFFFFFF).withBold(true))
                .append(Component.literal(" " + def.id).withStyle(Style.EMPTY.withBold(false).withColor(ChatFormatting.DARK_GRAY))), false);
        line(source, "durability", String.valueOf(def.properties.durability));
        line(source, "damage_bonus", trim(def.properties.attack_damage_bonus));
        line(source, "speed", trim(def.properties.speed));
        line(source, "harvest_level", String.valueOf(def.properties.harvest_level));
        line(source, "enchantability", String.valueOf(def.properties.enchantability));
        line(source, "rarity", String.valueOf(def.properties.rarity));
        line(source, "recipe", def.recipe.recipe_type + (def.hasBaseTier()
                && def.getRecipeType() == net.jaams.weaponry_ex.data.TierRecipe.RecipeType.SMITHING ? " ← " + def.tier.base_tier : ""));
        List<String> weapons = new ArrayList<>();
        entry.specs().forEach(spec -> weapons.add(spec.name()));
        line(source, "weapons", String.join(", ", weapons));
        if (def.on_use != null && def.on_use.enabled) {
            line(source, "ability", def.on_use.kind() + " (" + trim(def.on_use.cooldown / 20.0F) + " s)");
        }
        int effects = net.jaams.weaponry_ex.data.TierHitEffects.eligible(def.on_hit, ItemStack.EMPTY).size();
        line(source, "effects", String.valueOf(effects));
        return 1;
    }

    private static void line(CommandSourceStack source, String key, String value) {
        source.sendSuccess(() -> Component.literal(" ").append(Component.translatable("commands.jaams_weaponry_ex.info." + key)
                .withStyle(ChatFormatting.GRAY)).append(Component.literal(": " + value).withStyle(ChatFormatting.WHITE)), false);
    }

    private static String trim(float value) {
        return value == Math.rint(value) ? String.valueOf((int) value) : String.valueOf(value);
    }

    // --------------------------------------------------------------------------------------------
    // Operators
    // --------------------------------------------------------------------------------------------

    /**
     * Reads every file again: what needs no restart is copied onto the definitions the items use, the data (recipes,
     * tags, loot) is built again; what needs a restart is listed. Each player's game draws the looks from its own files.
     */
    private static int reload(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        TierLoader.Scan scan = TierLoader.scan();
        Map<String, TierDefinition> fresh = new LinkedHashMap<>();
        for (TierDefinition def : scan.tiers()) {
            fresh.putIfAbsent(def.id, def);
        }
        int applied = 0;
        List<String> restart = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        for (TieredItems.TierEntry entry : TieredItems.getTierEntries().values()) {
            TierDefinition live = entry.definition();
            TierDefinition next = fresh.remove(live.id);
            if (next == null) {
                removed.add(live.id);
                continue;
            }
            List<String> changes = HotFields.restartChanges(live, next);
            if (!changes.isEmpty()) {
                restart.add(live.id + " (" + String.join(", ", changes) + ")");
            }
            HotFields.copy(next, live);
            applied++;
        }
        TierItemHooks.changed();
        List<String> added = new ArrayList<>(fresh.keySet());

        // The data built from the definitions: recipes, tags, loot.
        MinecraftServer server = source.getServer();
        PackRepository packs = server.getPackRepository();
        packs.reload();
        server.reloadResources(packs.getSelectedIds()).exceptionally(error -> {
            JaamsWeaponryExMod.LOGGER.warn("Could not reload the data after /jaams weaponry ex reload", error);
            return null;
        });
        // In singleplayer the client shares the definitions: its models and colours are built again too.
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> net.jaams.weaponry_ex.client.ClientReload::resources);
        // Every other player's game takes the server's new values (its own come back when it leaves).
        net.jaams.weaponry_ex.network.TierSync.sendToPlayers(server);

        int errors = 0;
        for (TierReport report : scan.reports()) {
            errors += report.count(TierIssue.Severity.ERROR);
        }
        int count = applied;
        source.sendSuccess(() -> Component.translatable("commands.jaams_weaponry_ex.reload.done", count)
                .withStyle(ChatFormatting.GREEN), true);
        if (!restart.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("commands.jaams_weaponry_ex.reload.restart",
                    String.join("; ", restart)).withStyle(ChatFormatting.YELLOW), false);
        }
        if (!added.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("commands.jaams_weaponry_ex.reload.added",
                    String.join(", ", added)).withStyle(ChatFormatting.YELLOW), false);
        }
        if (!removed.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("commands.jaams_weaponry_ex.reload.removed",
                    String.join(", ", removed)).withStyle(ChatFormatting.YELLOW), false);
        }
        if (errors > 0) {
            int found = errors;
            source.sendSuccess(() -> Component.translatable("commands.jaams_weaponry_ex.reload.errors", found)
                    .withStyle(Style.EMPTY.withColor(ChatFormatting.RED).withClickEvent(
                            new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/jaams weaponry ex validate"))), false);
        }
        if (server.isDedicatedServer()) {
            source.sendSuccess(() -> Component.translatable("commands.jaams_weaponry_ex.reload.clients")
                    .withStyle(ChatFormatting.GRAY), false);
        }
        return applied;
    }

    /** The problems of the files as they are now on disk (and, with the game running, of their ids). */
    private static int validate(CommandContext<CommandSourceStack> context, String only) {
        CommandSourceStack source = context.getSource();
        TierLoader.Scan scan = TierLoader.scan();
        int errors = 0;
        int warnings = 0;
        int shown = 0;
        int files = 0;
        for (TierReport report : scan.reports()) {
            if (only != null && !only.equals(report.id())) {
                continue;
            }
            files++;
            if (report.definition() != null) {
                try {
                    TierValidator.audit(report.definition(), report, true);
                } catch (RuntimeException e) {
                    // The registry checks are a bonus.
                }
            }
            int e = report.count(TierIssue.Severity.ERROR);
            int w = report.count(TierIssue.Severity.WARN);
            errors += e;
            warnings += w;
            if (e + w == 0) {
                continue;
            }
            String name = report.id() == null || report.id().isBlank() ? report.source() : report.id();
            source.sendSuccess(() -> Component.literal(name).withStyle(e > 0 ? ChatFormatting.RED : ChatFormatting.YELLOW)
                    .append(Component.translatable("commands.jaams_weaponry_ex.validate.counts", e, w)
                            .withStyle(ChatFormatting.GRAY)), false);
            for (TierIssue issue : report.issues()) {
                if (issue.severity() == TierIssue.Severity.INFO || shown >= MAX_ISSUES) {
                    continue;
                }
                shown++;
                source.sendSuccess(() -> Component.literal("  " + issue.message()).withStyle(
                        issue.severity() == TierIssue.Severity.ERROR ? ChatFormatting.RED : ChatFormatting.YELLOW), false);
            }
        }
        if (only != null && files == 0) {
            source.sendFailure(Component.translatable("commands.jaams_weaponry_ex.unknown_tier", only));
            return 0;
        }
        int e = errors;
        int w = warnings;
        int f = files;
        source.sendSuccess(() -> Component.translatable("commands.jaams_weaponry_ex.validate.done", f, e, w)
                .withStyle(e > 0 ? ChatFormatting.RED : w > 0 ? ChatFormatting.YELLOW : ChatFormatting.GREEN), false);
        return e == 0 ? 1 : 0;
    }

    private static int give(CommandContext<CommandSourceStack> context, int count) throws CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(context, "players");
        TieredItems.TierEntry entry = entry(StringArgumentType.getString(context, "tier"));
        String weapon = StringArgumentType.getString(context, "weapon");
        Item item = null;
        for (int i = 0; i < entry.specs().size() && i < entry.weapons().size(); i++) {
            WeaponSpec spec = entry.specs().get(i);
            if (spec.name().equals(weapon) || spec.registryName().equals(weapon)) {
                RegistryObject<Item> registered = entry.weapons().get(i);
                item = registered.isPresent() ? registered.get() : null;
            }
        }
        if (item == null) {
            throw UNKNOWN_WEAPON.create(weapon);
        }
        for (ServerPlayer player : players) {
            ItemStack stack = new ItemStack(item, count);
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
        }
        Item given = item;
        source(context).sendSuccess(() -> Component.translatable("commands.jaams_weaponry_ex.give", count,
                new ItemStack(given).getDisplayName(), players.size()), true);
        return players.size();
    }

    private static int export(CommandContext<CommandSourceStack> context, String id) throws CommandSyntaxException {
        TieredItems.TierEntry entry = entry(id);
        TierDefinition def = entry.definition();
        DefinitionFiles.Kind kind = def.standalone ? DefinitionFiles.Kind.ITEM : DefinitionFiles.Kind.TIER;
        // The file as it is on disk (its JSON, not the parsed one, so comments of keys and defaults stay as written).
        com.google.gson.JsonObject json = null;
        for (DefinitionFiles.Entry file : DefinitionFiles.list(kind)) {
            if (file.id().equals(def.id)) {
                json = file.json();
            }
        }
        if (json == null) {
            json = DefinitionFiles.GSON.toJsonTree(def).getAsJsonObject();
        }
        try {
            Path zip = DefinitionPacks.export(kind, json);
            String shown = zip.toAbsolutePath().toString();
            source(context).sendSuccess(() -> Component.translatable("commands.jaams_weaponry_ex.export",
                    Component.literal(zip.getFileName().toString()).withStyle(Style.EMPTY.withUnderlined(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, shown))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(shown))))), true);
            return 1;
        } catch (java.io.IOException | RuntimeException e) {
            source(context).sendFailure(Component.translatable("commands.jaams_weaponry_ex.export.failed", e.getMessage()));
            return 0;
        }
    }

    private static CommandSourceStack source(CommandContext<CommandSourceStack> context) {
        return context.getSource();
    }

    private static TieredItems.TierEntry entry(String id) throws CommandSyntaxException {
        TieredItems.TierEntry entry = TieredItems.getTierEntries().get(id);
        if (entry == null) {
            throw UNKNOWN_TIER.create(id);
        }
        return entry;
    }
}
