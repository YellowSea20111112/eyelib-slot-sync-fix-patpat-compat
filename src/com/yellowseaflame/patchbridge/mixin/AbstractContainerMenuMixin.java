package com.yellowseaflame.patchbridge.mixin;

import com.yellowseaflame.patchbridge.SlotTriggerState;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Supplier;

/**
 * 在 {@code triggerSlotListeners} 的执行窗口内置位，供 {@link ItemTrackApiMixin} 判断上下文。
 * 本方法体不做任何逻辑改动，只负责标记进入/退出。
 */
@Mixin(AbstractContainerMenu.class)
public class AbstractContainerMenuMixin {

    @Inject(method = "triggerSlotListeners", at = @At("HEAD"))
    private void patchbridge$enterSlotTrigger(int slot, ItemStack stack, Supplier<ItemStack> supplier, CallbackInfo ci) {
        SlotTriggerState.enter();
    }

    @Inject(method = "triggerSlotListeners", at = @At("RETURN"))
    private void patchbridge$exitSlotTrigger(int slot, ItemStack stack, Supplier<ItemStack> supplier, CallbackInfo ci) {
        SlotTriggerState.exit();
    }
}
