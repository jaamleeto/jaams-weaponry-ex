package net.jaams.weaponry_ex.mixins.command;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import net.jaams.weaponry_ex.registry.BaseTiers;

import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.resources.ResourceLocation;

/** The item suggestions of /give (and every item argument) leave out the base mod's weapons their tier leaves out. */
@Mixin(ItemParser.class)
public abstract class ItemParserMixin {

    @Redirect(method = { "suggestItem", "suggestItemIdOrTag" }, require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/commands/SharedSuggestionProvider;suggestResource(Ljava/util/stream/Stream;Lcom/mojang/brigadier/suggestion/SuggestionsBuilder;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Suggestions> jaams_weaponry_ex$hideLeftOut(Stream<ResourceLocation> ids, SuggestionsBuilder builder) {
        Set<ResourceLocation> hidden = BaseTiers.hiddenIds();
        return SharedSuggestionProvider.suggestResource(hidden.isEmpty() ? ids : ids.filter(id -> !hidden.contains(id)), builder);
    }
}
