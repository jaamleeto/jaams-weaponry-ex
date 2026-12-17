package net.jaams.weaponry_ex.mixins.tags;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.jaams.weaponry_ex.registry.BaseTiers;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagEntry;

/**
 * A tag naming a base mod weapon that was not registered (its tier removes it) skips that entry instead of failing as a
 * whole: without this, one removed weapon would empty every tag of the base mod that lists it.
 */
@Mixin(TagEntry.class)
public abstract class TagEntryMixin {

    @Shadow
    @Final
    private ResourceLocation id;

    @Shadow
    @Final
    private boolean tag;

    @Inject(method = "build", at = @At("HEAD"), cancellable = true)
    private <T> void jaams_weaponry_ex$removedWeapon(TagEntry.Lookup<T> lookup, java.util.function.Consumer<T> out,
            CallbackInfoReturnable<Boolean> cir) {
        if (!tag && BaseTiers.handles(id.getNamespace()) && BaseTiers.removed(id)) {
            cir.setReturnValue(true);
        }
    }
}
