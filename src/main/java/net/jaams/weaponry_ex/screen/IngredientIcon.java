package net.jaams.weaponry_ex.screen;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModFileInfo;

/**
 * How an ingredient is drawn in the editors: an item as itself; a tag ("#forge:ingots/iron") as its items one after
 * the other (a second each, as recipe viewers do) with a small tag in the corner, or a tag alone when it has none; an
 * item that does not exist (a mod not installed) as a barrier.
 */
@OnlyIn(Dist.CLIENT)
public final class IngredientIcon {

    /** The items of each tag read from the mods' files (when no world has given the game its tags yet). */
    private static final Map<ResourceLocation, List<Item>> FROM_FILES = new ConcurrentHashMap<>();

    private IngredientIcon() {
    }

    /** Draws "a:item" or "#a:tag" at a 16x16 slot. */
    public static void draw(GuiGraphics graphics, @Nullable String value, int x, int y) {
        if (value == null || value.isBlank()) {
            return;
        }
        String trimmed = value.trim();
        if (trimmed.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(trimmed.substring(1));
            List<Item> items = tag == null ? List.of() : tagItems(tag);
            if (items.isEmpty()) {
                graphics.renderFakeItem(new ItemStack(Items.NAME_TAG), x, y);
            } else {
                graphics.renderFakeItem(new ItemStack(items.get(cycle(items.size()))), x, y);
                tagBadge(graphics, x, y);
            }
            return;
        }
        Item item = item(trimmed);
        graphics.renderFakeItem(new ItemStack(item != null ? item : Items.BARRIER), x, y);
    }

    /** The registered item of an id, or null. */
    @Nullable
    public static Item item(String value) {
        ResourceLocation id = ResourceLocation.tryParse(value.trim());
        return id != null && BuiltInRegistries.ITEM.containsKey(id) ? BuiltInRegistries.ITEM.get(id) : null;
    }

    /** The small tag drawn over a tag's item, so it reads as "any of these". */
    public static void tagBadge(GuiGraphics graphics, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(x - 1, y - 1, 200);
        graphics.pose().scale(0.5F, 0.5F, 1.0F);
        graphics.renderFakeItem(new ItemStack(Items.NAME_TAG), 0, 0);
        graphics.pose().popPose();
    }

    /** What a tooltip says about a tag: its id and how many items it has (the first few named). */
    public static Component tagName(ResourceLocation tag) {
        List<Item> items = tagItems(tag);
        MutableComponent text = Component.translatable("screen.jaams_weaponry_ex.ingredient.tag", "#" + tag);
        text.append(Component.literal("\n")).append(Component.translatable("screen.jaams_weaponry_ex.ingredient.tag_items",
                items.size()).withStyle(ChatFormatting.GRAY));
        for (int i = 0; i < Math.min(5, items.size()); i++) {
            text.append(Component.literal("\n  ")).append(new ItemStack(items.get(i)).getHoverName().copy()
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        if (items.size() > 5) {
            text.append(Component.literal("\n  ...").withStyle(ChatFormatting.DARK_GRAY));
        }
        return text;
    }

    /** Which of n things to show now (one a second). */
    public static int cycle(int n) {
        return n <= 1 ? 0 : (int) ((System.currentTimeMillis() / 1000L) % n);
    }

    /**
     * The items of a tag: the game's own when a world gave it its tags, otherwise read from the "tags/items" files
     * of every mod (Minecraft's included), following the tags inside it.
     */
    public static List<Item> tagItems(ResourceLocation tag) {
        try {
            var bound = BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, tag));
            if (bound.isPresent() && bound.get().size() > 0) {
                List<Item> out = new ArrayList<>();
                for (Holder<Item> holder : bound.get()) {
                    out.add(holder.value());
                }
                return out;
            }
        } catch (RuntimeException e) {
            // Not bound yet: read the files.
        }
        return FROM_FILES.computeIfAbsent(tag, t -> {
            Set<ResourceLocation> ids = new LinkedHashSet<>();
            collect(t, ids, new HashSet<>());
            List<Item> out = new ArrayList<>();
            for (ResourceLocation id : ids) {
                if (BuiltInRegistries.ITEM.containsKey(id)) {
                    out.add(BuiltInRegistries.ITEM.get(id));
                }
            }
            return out;
        });
    }

    private static void collect(ResourceLocation tag, Set<ResourceLocation> out, Set<ResourceLocation> seen) {
        if (!seen.add(tag) || ModList.get() == null) {
            return;
        }
        String path = "data/" + tag.getNamespace() + "/tags/items/" + tag.getPath() + ".json";
        for (IModFileInfo info : ModList.get().getModFiles()) {
            try {
                Path file = info.getFile().findResource(path.split("/"));
                if (file == null || !Files.exists(file)) {
                    continue;
                }
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                    if (json.has("replace") && json.get("replace").getAsBoolean()) {
                        out.clear();
                    }
                    if (!json.has("values")) {
                        continue;
                    }
                    for (JsonElement entry : json.getAsJsonArray("values")) {
                        String id = entry.isJsonObject() ? entry.getAsJsonObject().get("id").getAsString() : entry.getAsString();
                        if (id.startsWith("#")) {
                            ResourceLocation inner = ResourceLocation.tryParse(id.substring(1));
                            if (inner != null) {
                                collect(inner, out, seen);
                            }
                        } else {
                            ResourceLocation item = ResourceLocation.tryParse(id);
                            if (item != null) {
                                out.add(item);
                            }
                        }
                    }
                }
            } catch (Exception e) {
                // A file that can not be read adds nothing.
            }
        }
    }
}
