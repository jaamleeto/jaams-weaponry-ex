package net.jaams.weaponry_ex.mixins.registry;

import java.util.function.Supplier;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.jaams.weaponry_ex.registry.BaseTiers;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * The items Jaam's Weaponry and its addons register (see {@link BaseTiers#NAMESPACES}): the weapons of a tier this mod
 * takes over are not registered by them. They get a reference to the id, which is filled with the item this mod
 * registers under it (TieredItems.registerTaken), so their own code that uses it keeps working.
 */
@Mixin(value = DeferredRegister.class, remap = false)
public abstract class DeferredRegisterMixin<T> {

    @Shadow
    @Final
    private String modid;

    @Shadow
    @Final
    private ResourceKey<? extends Registry<T>> registryKey;

    @Inject(method = "register(Ljava/lang/String;Ljava/util/function/Supplier;)Lnet/minecraftforge/registries/RegistryObject;",
            at = @At("HEAD"), cancellable = true)
    private void jaams_weaponry_ex$takeOver(String name, Supplier<?> supplier, CallbackInfoReturnable<RegistryObject<?>> cir) {
        if (BaseTiers.handles(modid) && Registries.ITEM.equals(registryKey) && BaseTiers.take(modid, name)) {
            cir.setReturnValue(RegistryObject.create(new ResourceLocation(modid, name), registryKey.location(), modid));
        }
    }
}
