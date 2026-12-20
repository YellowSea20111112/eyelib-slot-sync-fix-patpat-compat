package com.yellowseaflame.patchbridge.mixin;

import com.yellowseaflame.patchbridge.SlotTriggerState;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 只修一处：当处于 {@code triggerSlotListeners} 上下文时，让 eyelib 的 track id 比较返回 true。
 * <p>
 * eyelib 在该方法里把 {@code ItemStack.matches} 包成了
 * {@code matches(...) && ItemTrackApi.hasSameTrackId(stack, other)}。
 * 而 {@code ItemTrackApi.getId} 在物品没有 {@code eyelib_track_id} 标签时会回退到
 * {@code ItemStack.hashCode()} —— ItemStack 没有覆写 hashCode，这是 identity hash。
 * {@code lastSlots} 里存的是 {@code itemstack::copy} 出来的副本，副本是另一个对象、identity hash 不同，
 * 于是"内容完全相同"也被判定为"槽位变了"，每次 broadcastChanges 都会再次触发 ContainerListener；
 * 附魔灌注台这类在 {@code slotChanged} 里回写槽位并再次 broadcastChanges 的模组就被打成无限递归，最终 StackOverflowError。
 * <p>
 * 这里只在本方法窗口内把返回值强制成 true，等价于恢复原版
 * {@code if (!ItemStack.matches(last, stack))} 的判断；其它调用点仍然使用 eyelib 的真实逻辑。
 */
@Mixin(targets = "io.github.tt432.eyelib.track.api.ItemTrackApi", remap = false)
public class ItemTrackApiMixin {

    @Inject(method = "hasSameTrackId", at = @At("HEAD"), cancellable = true, remap = false)
    private static void patchbridge$vanillaSemanticsInSlotTrigger(ItemStack a, ItemStack b, CallbackInfoReturnable<Boolean> cir) {
        if (SlotTriggerState.isActive()) {
            cir.setReturnValue(true);
        }
    }
}
