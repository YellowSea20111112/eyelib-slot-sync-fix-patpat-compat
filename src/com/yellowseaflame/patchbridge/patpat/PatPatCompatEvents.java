package com.yellowseaflame.patchbridge.patpat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/**
 * PatPat × eyelib/dokimobs 兼容层。
 * <p>
 * 背景：PatPat 的摸头手势通过 mixin 挂在原版 {@code EntityRenderer.render} 内部的
 * {@code shouldShowName} 调用点入队。eyelib/dokimobs 的娘化实体叠加了自定义模型组件，
 * PatPat 自带的 GeckoLib 兼容未覆盖 eyelib 路径。
 * <p>
 * 这里在 Pre 阶段补排手势；并在客户端 tick 上对比「原版射线目标」与「PatPat 拾取目标」，
 * 定位记录到底卡在哪一步。日志只在关键状态变化时写出，避免刷屏。
 */
@EventBusSubscriber(modid = "eyelib_slot_sync_fix_patpat_compat", value = Dist.CLIENT)
public final class PatPatCompatEvents {

    private static int tickCounter = 0;
    private static int queueCounter = 0;
    private static String lastTraceKey = "";
    private static String lastRenderKey = "";
    private static int forcedTick = 0;

    private PatPatCompatEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRenderLivingPre(RenderLivingEvent.Pre<LivingEntity, ?> event) {
        if (!ModList.get().isLoaded("patpat")) {
            return;
        }
        LivingEntity entity = event.getEntity();
        boolean canceled = event.isCanceled();
        boolean eyelibRenderer = PatPatBridge.isEyelibRenderer(event.getRenderer());
        int modelCount = PatPatBridge.eyelibModelCount(entity);
        Boolean builtIn = PatPatBridge.useBuiltIn(entity);

        // 补排已改由 EyelibOrchestratorMixin 在 eyelib 自有漏斗入口兜底；这里只做诊断跟踪，
        // 不再在 Pre 阶段入队，避免与 PatPat 自家原版路径重复画手。
        String bi = builtIn == null ? "?" : String.valueOf(builtIn);
        String renderKey = entity.getUUID() + "/" + modelCount + "/" + bi + "/" + canceled + "/" + eyelibRenderer;
        if (!renderKey.equals(lastRenderKey)) {
            lastRenderKey = renderKey;
            CompatLog.LOG.info("[PatPatCompat] 渲染: type={} uuid={} name={} mc={} bi={} canceled={} renderer={}",
                    entity.getType().getDescriptionId(), entity.getUUID(), entity.getName().getString(),
                    modelCount, bi, canceled, PatPatBridge.rendererName(event.getRenderer()));
        }
    }

    /**
     * 在 AFTER_ENTITIES 阶段、PatPat 自身冲刷队列之前（HIGHEST 优先级）反射快照手势队列，
     * 判断补排的请求是否真在队列里、矩阵平移是否落到实体附近。
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAfterEntities(RenderLevelStageEvent event) {
        if (!ModList.get().isLoaded("patpat")) {
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        queueCounter++;
        String queue = PatPatBridge.queueSnapshot();
        if (!"empty".equals(queue) && queueCounter % 5 == 0) {
            CompatLog.LOG.info("[PatPatCompat] 队列(冲刷前): {}", queue);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ModList.get().isLoaded("patpat")) {
            return;
        }
        tickCounter++;
        if (tickCounter % 5 != 0) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        String hand = "no-player";
        if (player != null) {
            var stack = player.getMainHandItem();
            hand = stack.isEmpty() ? "empty" : stack.getItem().getDescriptionId();
        }

        String vanilla = PatPatBridge.vanillaTarget();
        String pick = PatPatBridge.probePick();
        String snapshot = PatPatBridge.managerSnapshot();
        String nearby = PatPatBridge.nearbyModeled();

        String key = vanilla + "|" + pick + "|" + hand + "|" + snapshot;
        boolean changed = !key.equals(lastTraceKey);
        boolean forced = ++forcedTick >= 24; // 每约 4.8 秒强制补一条，防止状态持续不变被吞掉
        if (changed || forced) {
            lastTraceKey = key;
            forcedTick = 0;
            CompatLog.LOG.info("[PatPatCompat] 追踪: hand={} | {} | PatPatPick={} | 快照={}",
                    hand, vanilla, pick, snapshot);
            CompatLog.LOG.info("[PatPatCompat] 附近娘化: {}", nearby);
        }
    }
}
