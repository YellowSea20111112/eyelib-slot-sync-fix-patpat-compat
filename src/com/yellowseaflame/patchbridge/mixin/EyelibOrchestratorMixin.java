package com.yellowseaflame.patchbridge.mixin;

import com.yellowseaflame.patchbridge.patpat.PatPatBridge;
import io.github.tt432.eyelib.bridge.client.RenderEntityParams;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 在 eyelib 自有渲染漏斗入口兜底补排 PatPat 摸头手势。
 * <p>
 * 娘化模型由 {@code io.github.tt432.eyelib.client.render.EntityRenderOrchestrator
 * #renderEntityFromParams(RenderEntityParams)} 绘制，两条渲染路径（Pre 适配器、
 * 不调 super 的自有渲染器）都汇入这个静态方法；它不经过原版
 * {@code EntityRenderer.render}，所以 PatPat 挂在原版链路上的 mixin 钩子收不到娘化实体。
 * <p>
 * 这里在漏斗 HEAD 反射取出参数记录，交给 {@link PatPatBridge#queueHandFromEyelibParams}
 * 复用 PatPat 现成的入队逻辑。eyelib 为可选依赖：目标类不存在时本 mixin 静默跳过。
 */
@Mixin(targets = "io.github.tt432.eyelib.client.render.EntityRenderOrchestrator", remap = false)
public final class EyelibOrchestratorMixin {

    private EyelibOrchestratorMixin() {
    }

    @Inject(
            method = "renderEntityFromParams",
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private static void patchbridge$queuePatPatHand(RenderEntityParams params, CallbackInfoReturnable<Boolean> cir) {
        PatPatBridge.queueHandFromEyelibParams(params);
    }
}
