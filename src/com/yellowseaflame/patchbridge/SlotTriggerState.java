package com.yellowseaflame.patchbridge;

/**
 * 线程内的触发深度标记。
 * <p>
 * 目的：只在 {@code AbstractContainerMenu.triggerSlotListeners} 的执行窗口内，
 * 把 eyelib 在 {@code ItemStack.matches} 上额外叠加的 track id 判断还原成原版语义，
 * 其它任何地方（物品同步、拆分、渲染）都不受影响。
 */
public final class SlotTriggerState {

    private static final ThreadLocal<int[]> DEPTH = ThreadLocal.withInitial(() -> new int[1]);

    private SlotTriggerState() {
    }

    public static void enter() {
        DEPTH.get()[0]++;
    }

    public static void exit() {
        int[] d = DEPTH.get();
        if (d[0] > 0) {
            d[0]--;
        }
    }

    public static boolean isActive() {
        return DEPTH.get()[0] > 0;
    }
}
