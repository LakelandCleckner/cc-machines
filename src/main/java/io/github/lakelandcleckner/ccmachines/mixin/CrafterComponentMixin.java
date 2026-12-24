package io.github.lakelandcleckner.ccmachines.mixin;

import aztech.modern_industrialization.machines.components.CrafterComponent;
import aztech.modern_industrialization.machines.recipe.condition.MachineProcessCondition;
import io.github.lakelandcleckner.ccmachines.MachineSwitch;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Lets a script pause any crafting machine, steam ones included, exactly as MI's redstone module does. */
@Mixin(value = CrafterComponent.class, remap = false)
public abstract class CrafterComponentMixin {
    @Shadow
    @Final
    private MachineProcessCondition.Context conditionContext;

    @Redirect(method = "tickRecipe", require = 0, at = @At(value = "INVOKE",
        target = "Laztech/modern_industrialization/machines/components/CrafterComponent$Behavior;isEnabled()Z"))
    private boolean ccmachines$isEnabled(CrafterComponent.Behavior behavior) {
        return behavior.isEnabled() && !MachineSwitch.isOff(conditionContext.getBlockEntity());
    }
}
