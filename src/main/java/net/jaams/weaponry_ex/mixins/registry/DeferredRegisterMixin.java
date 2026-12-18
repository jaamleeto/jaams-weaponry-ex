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
            at = @At("HEAD"), cancellable = true, require = 1)
    private void jaams_weaponry_ex$takeOver(String name, Supplier<?> supplier, CallbackInfoReturnable<RegistryObject<?>> cir) {
        if (BaseTiers.handles(modid) && Registries.ITEM.equals(registryKey) && BaseTiers.take(this, modid, name)) {
            cir.setReturnValue(RegistryObject.create(ResourceLocation.fromNamespaceAndPath(modid, name), registryKey.location(), modid));
        }
    }

    /**
     * The register put on the mod's bus: only then are its items made. Jaam's Weaponry fills some registers only when
     * another mod is there (Rosegold with Caves and Depths...): their weapons count as that mod's only once it does.
     */
    @Inject(method = "register(Lnet/minecraftforge/eventbus/api/IEventBus;)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void jaams_weaponry_ex$attached(net.minecraftforge.eventbus.api.IEventBus bus,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if (BaseTiers.handles(modid) && Registries.ITEM.equals(registryKey)) {
            if (BaseTiers.alreadyAttached(this)) {
                // Put on its bus already (this mod registers that tier without the mod it waits for): once is enough.
                ci.cancel();
                return;
            }
            BaseTiers.attached(this);
        }
    }
}
