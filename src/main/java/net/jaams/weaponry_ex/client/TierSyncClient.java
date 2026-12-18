package net.jaams.weaponry_ex.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.HotFields;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.item.TierItemHooks;
import net.jaams.weaponry_ex.network.TierSync;
import net.jaams.weaponry_ex.registry.TieredItems;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * The client's side of {@link TierSync}: while connected to another game's server, the definitions the items read
 * take the server's values for everything that needs no restart, so what the player sees (looks, names, tooltips,
 * stats) is what the server uses. This game's own values are kept and put back when the player leaves.
 */
@OnlyIn(Dist.CLIENT)
public final class TierSyncClient {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    /** This game's own definitions (id to JSON), for the tiers that take the server's values now. */
    private static final Map<String, String> OWN = new LinkedHashMap<>();

    private TierSyncClient() {
    }

    /**
     * Uses the server's definitions given (id to JSON). Returns what the chat says (null: nothing): which tiers take the
     * server's values, and what of them still differs until both games have the same files (what needs a restart).
     */
    @Nullable
    public static Component useServer(Map<String, String> server, boolean update) {
        if (server.isEmpty()) {
            return null;
        }
        List<String> used = new ArrayList<>();
        List<String> restart = new ArrayList<>();
        for (Map.Entry<String, String> each : server.entrySet()) {
            TieredItems.TierEntry entry = TieredItems.getTierEntries().get(each.getKey());
            if (entry == null) {
                continue;
            }
            TierDefinition live = entry.definition();
            TierDefinition theirs;
            try {
                theirs = GSON.fromJson(each.getValue(), TierDefinition.class);
            } catch (JsonParseException | IllegalStateException e) {
                JaamsWeaponryExMod.LOGGER.warn("Could not read the server's definition of '{}'", each.getKey(), e);
                continue;
            }
            if (theirs == null) {
                continue;
            }
            theirs.id = live.id;
            theirs.standalone = live.standalone;
            theirs.sourceWeapon = live.sourceWeapon;
            OWN.computeIfAbsent(live.id, id -> GSON.toJson(live));
            List<String> changes = HotFields.restartChanges(live, theirs);
            if (!changes.isEmpty()) {
                restart.add(live.id + " (" + String.join(", ", changes) + ")");
            }
            HotFields.copy(theirs, live);
            used.add(live.id);
        }
        if (used.isEmpty()) {
            return null;
        }
        rebuilt();
        MutableComponent text = Component.translatable(update ? "jaams_weaponry_ex.sync.updated" : "jaams_weaponry_ex.sync.changed",
                String.join(", ", used)).withStyle(ChatFormatting.YELLOW);
        if (!restart.isEmpty()) {
            text.append("\n").append(Component.translatable("jaams_weaponry_ex.sync.restart", String.join("; ", restart))
                    .withStyle(ChatFormatting.GOLD));
        }
        return text;
    }

    /** The server's values after it read its files again (not in this game's own server). */
    public static void update(List<TierSync.Summary> tiers) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.isLocalServer()) {
            return;
        }
        Map<String, String> differing = new LinkedHashMap<>();
        for (TierSync.Summary theirs : tiers) {
            TieredItems.TierEntry entry = TieredItems.getTierEntries().get(theirs.id());
            if (entry != null && TierSync.checksum(entry.definition()) != theirs.checksum()) {
                String json = theirs.json();
                if (json != null) {
                    differing.put(theirs.id(), json);
                }
            }
        }
        Component message = useServer(differing, true);
        if (message != null && minecraft.player != null) {
            minecraft.player.displayClientMessage(message, false);
        }
    }

    /** Puts this game's own values back (the player left the server). */
    public static void restore() {
        if (OWN.isEmpty()) {
            return;
        }
        for (Map.Entry<String, String> each : OWN.entrySet()) {
            TieredItems.TierEntry entry = TieredItems.getTierEntries().get(each.getKey());
            if (entry == null) {
                continue;
            }
            try {
                TierDefinition own = GSON.fromJson(each.getValue(), TierDefinition.class);
                own.id = entry.definition().id;
                own.standalone = entry.definition().standalone;
                own.sourceWeapon = entry.definition().sourceWeapon;
                HotFields.copy(own, entry.definition());
            } catch (RuntimeException e) {
                JaamsWeaponryExMod.LOGGER.warn("Could not put back this game's definition of '{}'", each.getKey(), e);
            }
        }
        OWN.clear();
        rebuilt();
    }

    /** Whether a tier takes the server's values now. */
    public static boolean usesServer(String id) {
        return OWN.containsKey(id);
    }

    private static void rebuilt() {
        TierItemHooks.changed();
        ClientReload.resources();
    }
}
