package com.yellowseaflame.patchbridge.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yellowseaflame.patchbridge.thermal.ThermalMaskBridge;
import io.github.tt432.eyelib.animation.ModelRuntimeData;
import io.github.tt432.eyelib.bridge.client.render.VertexConsumerPort;
import io.github.tt432.eyelib.bridge.client.render.bake.BakedModel;
import io.github.tt432.eyelib.bridge.client.render.skinning.SkinningSession;
import io.github.tt432.eyelib.client.render.RenderParams;
import io.github.tt432.eyelib.model.Model;
import io.github.tt432.eyelib.model.ModelVisitContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * GPU 蒙皮旁路：保留 eyelib 原本的 GPU 主渲染，另在 CPU 侧把娘化模型的轮廓顶点
 * 补写进被 TACZ 热成像包装的 {@code MultiBufferSource}，让 mask 收集到娘化实体。
 * <p>
 * eyelib 走 GPU 路径时，{@code HighSpeedRenderModelVisitor.visitPreBone} 见到非空
 * 蒙皮会话就只 {@code appendBone} 记录骨骼姿态后直接返回，几何由 GPU 批次独立直出，
 * 不经过缓冲源；TACZ 的白色轮廓 mask 只挂钩缓冲源收集顶点，于是娘化实体进不了 mask。
 * 这里在原方法返回后，对同一根可见骨骼按当前骨骼姿态把烘焙顶点变换一份写到
 * {@code RenderParams.consumer()}，镜像进热成像 mask；GPU 主渲染流程不受影响。
 * <p>
 * 仅在 {@link ThermalMaskBridge#isActive()} 为真（热成像收集阶段）时补写，平时零开销；
 * 静态实例化（StaticSkinning）与无蒙皮（CPU）路径不在此处理。eyelib / TACZ 为可选依赖，
 * 目标类不存在时本 mixin 静默跳过。
 */
@Mixin(targets = "io.github.tt432.eyelib.client.render.visitor.HighSpeedRenderModelVisitor", remap = false)
public final class ThermalMaskPassthroughMixin {

    private ThermalMaskPassthroughMixin() {
    }

    @Inject(
            method = "visitPreBone",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private void patchbridge$passthroughOutline(RenderParams renderParams, ModelVisitContext context,
                                                 Model.Bone bone, ModelRuntimeData data, CallbackInfo ci) {
        // 只在热成像收集阶段补写；平时直接返回，不触碰 GPU 主渲染。
        if (!ThermalMaskBridge.isActive()) {
            return;
        }
        // 仅补 GPU 蒙皮路径；无蒙皮会话（CPU 路径）原本就写缓冲源，无需重复。
        SkinningSession skinning = renderParams.skinning();
        if (skinning == null) {
            return;
        }
        // 静态实例化路径走整体 rootPose，逐骨骼旁路不适用。
        if (context.contains("StaticSkinning")) {
            return;
        }

        BakedModel baked = context.get("BackedModel");
        if (baked == null) {
            return;
        }
        BakedModel.BakedBone bakedBone = baked.bones().get(bone.id());
        if (bakedBone == null) {
            return;
        }
        if (!renderParams.partVisibility().getOrDefault(bone.id(), true)) {
            return;
        }
        VertexConsumer consumer = renderParams.consumer();
        if (consumer == null) {
            return;
        }

        PoseStack.Pose last = renderParams.poseStack().last();
        bakedBone.transformPos(last.pose());
        bakedBone.transformNormal(last.normal());

        float r = 1.0f;
        float g = 1.0f;
        float b = 1.0f;
        float a = 1.0f;
        float[] tint = renderParams.tintColor();
        if (tint != null) {
            r = Math.max(0.0f, Math.min(1.0f, tint[0]));
            g = Math.max(0.0f, Math.min(1.0f, tint[1]));
            b = Math.max(0.0f, Math.min(1.0f, tint[2]));
            a = Math.max(0.0f, Math.min(1.0f, tint[3]));
        }

        int overlay = renderParams.overlay();
        int light = renderParams.light();
        int vertexSize = bakedBone.vertexSize();
        for (int i = 0; i < vertexSize; ++i) {
            VertexConsumerPort.vertex(
                    consumer,
                    bakedBone.positionResult()[i * 3],
                    bakedBone.positionResult()[i * 3 + 1],
                    bakedBone.positionResult()[i * 3 + 2],
                    r, g, b, a,
                    bakedBone.u()[i],
                    bakedBone.v()[i],
                    overlay, light,
                    bakedBone.normalResult()[i * 3],
                    bakedBone.normalResult()[i * 3 + 1],
                    bakedBone.normalResult()[i * 3 + 2]
            );
        }
    }
}
