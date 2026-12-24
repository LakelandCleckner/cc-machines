package io.github.lakelandcleckner.ccmachines;

import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * On/off for Modern Industrialization machines. MI only has it through a redstone module item, so a mixin adds a
 * switched-off flag to every machine. It is saved with the machine, so it survives restarts and goes when the machine does.
 */
public interface MachineSwitch {
    boolean ccmachines$isOff();

    void ccmachines$setOff(boolean off);

    static boolean isOff(BlockEntity be) {
        return be instanceof MachineSwitch s && s.ccmachines$isOff();
    }
}
