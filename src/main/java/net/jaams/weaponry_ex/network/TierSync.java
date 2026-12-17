package net.jaams.weaponry_ex.network;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.zip.CRC32;

import javax.annotation.Nullable;

import org.apache.commons.lang3.tuple.Pair;

import com.google.gson.Gson;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.registry.TieredItems;

import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.HandshakeHandler;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Checks, while a player joins a server, that both have the same tiers. The items are made from the definitions when
 * each game starts, so a client whose config differs would fail later in a confusing way; here it is told exactly what
 * differs:
 * <ul>
 * <li>a tier missing on one side, or made of other weapons: the client is disconnected with the list;</li>
 * <li>the same weapons with other values (colours, effects, numbers): the player joins and is told in the chat,
 * since only some of it shows (the server decides the effects; the client draws the looks).</li>
 * </ul>
 * Nothing is sent to a client of the same game (singleplayer, LAN host).
 */
public final class TierSync {

    private static final String VERSION = "1";
    private static final Gson GSON = new Gson();
    private static final int MAX_LINES = 8;

    public static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(new ResourceLocation(JaamsWeaponryExMod.MODID, "tiers"))
            .networkProtocolVersion(() -> VERSION)
            .clientAcceptedVersions(version -> true)
            .serverAcceptedVersions(version -> true)
            .simpleChannel();

    /** What the chat says once the player is in, when only values differ (null: nothing). */
    @Nullable
    private static volatile Component pending;

    private TierSync() {
    }

    /** One tier as the other side compares it: its id, its items, and a checksum of everything else. */
    public record Summary(String id, List<String> items, long checksum) {
    }

    public static final class Tiers implements IntSupplier {
        private final List<Summary> tiers;
        private int loginIndex;

        public Tiers(List<Summary> tiers) {
            this.tiers = tiers;
        }

        public List<Summary> tiers() {
            return tiers;
        }

        void setLoginIndex(int index) {
            loginIndex = index;
        }

        int getLoginIndex() {
            return loginIndex;
        }

        @Override
        public int getAsInt() {
            return loginIndex;
        }

        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(tiers.size());
            for (Summary summary : tiers) {
                buf.writeUtf(summary.id());
                buf.writeVarInt(summary.items().size());
                summary.items().forEach(buf::writeUtf);
                buf.writeLong(summary.checksum());
            }
        }

        static Tiers decode(FriendlyByteBuf buf) {
            int count = buf.readVarInt();
            List<Summary> tiers = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                String id = buf.readUtf();
                int items = buf.readVarInt();
                List<String> names = new ArrayList<>(items);
                for (int j = 0; j < items; j++) {
                    names.add(buf.readUtf());
                }
                tiers.add(new Summary(id, names, buf.readLong()));
            }
            return new Tiers(tiers);
        }
    }

    public static final class Ack implements IntSupplier {
        private int loginIndex;

        void setLoginIndex(int index) {
            loginIndex = index;
        }

        int getLoginIndex() {
            return loginIndex;
        }

        @Override
        public int getAsInt() {
            return loginIndex;
        }
    }

    public static void register() {
        CHANNEL.messageBuilder(Tiers.class, 0, NetworkDirection.LOGIN_TO_CLIENT)
                .loginIndex(Tiers::getLoginIndex, Tiers::setLoginIndex)
                .encoder(Tiers::encode)
                .decoder(Tiers::decode)
                .buildLoginPacketList(local -> local ? List.of()
                        : List.of(Pair.of(JaamsWeaponryExMod.MODID + ":tiers", new Tiers(local()))))
                .consumerNetworkThread(HandshakeHandler.biConsumerFor(TierSync::onTiers))
                .add();
        CHANNEL.messageBuilder(Ack.class, 1, NetworkDirection.LOGIN_TO_SERVER)
                .loginIndex(Ack::getLoginIndex, Ack::setLoginIndex)
                .encoder((ack, buf) -> {
                })
                .decoder(buf -> new Ack())
                .consumerNetworkThread(HandshakeHandler.indexFirst((handler, ack, context) -> context.get().setPacketHandled(true)))
                .add();
    }

    /** The tiers of this game, as they are compared. */
    public static List<Summary> local() {
        List<Summary> out = new ArrayList<>();
        for (TieredItems.TierEntry entry : TieredItems.entries()) {
            List<String> items = new ArrayList<>();
            entry.allItems().forEach(item -> items.add(item.getId().toString()));
            out.add(new Summary(entry.definition().id, items, checksum(entry.definition())));
        }
        return out;
    }

    /** A checksum of what a definition holds (its JSON as the loader read it). */
    public static long checksum(TierDefinition def) {
        com.google.gson.JsonObject tree = GSON.toJsonTree(def).getAsJsonObject();
        // Caches of the classes (filled when first read, on one side and not the other), not options of the file.
        if (tree.has("properties")) {
            tree.getAsJsonObject("properties").remove("parsedColor");
        }
        if (tree.has("tier")) {
            tree.getAsJsonObject("tier").remove("heavyName");
            tree.getAsJsonObject("tier").remove("doubleName");
        }
        CRC32 crc = new CRC32();
        crc.update(tree.toString().getBytes(StandardCharsets.UTF_8));
        return crc.getValue();
    }

    /** On the client: the server's tiers against this game's. */
    private static void onTiers(HandshakeHandler handler, Tiers message, Supplier<NetworkEvent.Context> context) {
        context.get().setPacketHandled(true);
        Comparison comparison = compare(message.tiers(), local());
        if (comparison.blocking()) {
            JaamsWeaponryExMod.LOGGER.warn("The server's tiers differ from this game's: {}", comparison.log());
            context.get().getNetworkManager().disconnect(comparison.disconnect());
            return;
        }
        pending = comparison.changed().isEmpty() ? null : comparison.chat();
        CHANNEL.reply(new Ack(), context.get());
    }

    /** The message for the chat, once (the client shows it when the player is in). */
    @Nullable
    public static Component takePending() {
        Component out = pending;
        pending = null;
        return out;
    }

    /** What differs between the server and this game. */
    public record Comparison(List<String> onlyServer, List<String> onlyClient, List<String> otherItems,
            List<String> changed) {

        public boolean blocking() {
            return !onlyServer.isEmpty() || !onlyClient.isEmpty() || !otherItems.isEmpty();
        }

        Component disconnect() {
            MutableComponent text = Component.translatable("jaams_weaponry_ex.sync.title").withStyle(ChatFormatting.GOLD);
            int lines = 0;
            lines = section(text, "jaams_weaponry_ex.sync.only_server", onlyServer, lines);
            lines = section(text, "jaams_weaponry_ex.sync.only_client", onlyClient, lines);
            section(text, "jaams_weaponry_ex.sync.other_items", otherItems, lines);
            text.append("\n\n").append(Component.translatable("jaams_weaponry_ex.sync.fix").withStyle(ChatFormatting.GRAY));
            return text;
        }

        private static int section(MutableComponent text, String key, List<String> ids, int lines) {
            if (ids.isEmpty() || lines >= MAX_LINES) {
                return lines;
            }
            String shown = String.join(", ", ids.subList(0, Math.min(ids.size(), 6)))
                    + (ids.size() > 6 ? " (+" + (ids.size() - 6) + ")" : "");
            text.append("\n\n").append(Component.translatable(key, shown).withStyle(ChatFormatting.WHITE));
            return lines + 1;
        }

        Component chat() {
            return Component.translatable("jaams_weaponry_ex.sync.changed", String.join(", ", changed))
                    .withStyle(ChatFormatting.YELLOW);
        }

        String log() {
            return "only on the server " + onlyServer + ", only here " + onlyClient + ", other items " + otherItems;
        }
    }

    public static Comparison compare(List<Summary> server, List<Summary> client) {
        Map<String, Summary> mine = new LinkedHashMap<>();
        client.forEach(summary -> mine.put(summary.id(), summary));
        List<String> onlyServer = new ArrayList<>();
        List<String> otherItems = new ArrayList<>();
        List<String> changed = new ArrayList<>();
        for (Summary theirs : server) {
            Summary own = mine.remove(theirs.id());
            if (own == null) {
                onlyServer.add(theirs.id());
            } else if (!own.items().equals(theirs.items())) {
                otherItems.add(theirs.id());
            } else if (own.checksum() != theirs.checksum()) {
                changed.add(theirs.id());
            }
        }
        return new Comparison(onlyServer, new ArrayList<>(mine.keySet()), otherItems, changed);
    }
}
