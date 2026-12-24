package io.github.lakelandcleckner.ccmachines.mixin;

import aztech.modern_industrialization.machines.MachineBlockEntity;
import aztech.modern_industrialization.machines.components.RedstoneControlComponent;
import io.github.lakelandcleckner.ccmachines.MachineSwitch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Generators, boilers, the nuclear reactor and storage units ask this before working. */
@Mixin(value = RedstoneControlComponent.class, remap = false)
public abstract class RedstoneControlComponentMixin {
    @Inject(method = "doAllowNormalOperation", at = @At("HEAD"), cancellable = true, require = 0)
    private void ccmachines$switchedOff(MachineBlockEntity machine, CallbackInfoReturnable<Boolean> cir) {
        if (MachineSwitch.isOff(machine)) cir.setReturnValue(false);
    }
}
