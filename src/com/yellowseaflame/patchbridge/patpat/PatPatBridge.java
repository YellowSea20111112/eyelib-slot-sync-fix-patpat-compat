package com.yellowseaflame.patchbridge.patpat;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 反射桥接 PatPat 的公开静态渲染 API，并顺带做 eyelib 自定义模型实体识别。
 * <p>
 * 本类不直接 import 任何 PatPat / eyelib 类型，所有调用都走反射；
 * 目标 mod 未安装或类结构对不上时按空处理，不触发 NoClassDefFoundError。
 * <p>
 * 只调用公开方法，不拷贝、不内嵌 PatPat / eyelib 源码。
 */
public final class PatPatBridge {

    private static final String RENDERER_CLASS = "net.lopymine.patpat.client.render.PatPatClientRenderer";
    private static final String RENDER_DATA_CLASS = "io.github.tt432.eyelib.capability.RenderData";
    private static final String EYELIB_RENDERER_CLASS = "io.github.tt432.eyelib.bridge.client.render.EyelibLivingEntityRenderer";
    private static final String MANAGER_CLASS = "net.lopymine.patpat.client.manager.PatPatClientManager";
    private static final String FEATURE_CLASS = "net.lopymine.patpat.client.render.feature.PatFeatureRenderer";
    private static final String VEC3F_CLASS = "net.lopymine.patpat.common.config.vector.Vec3f";

    /**
     * 娘化模型头顶相对原版碰撞箱高度的额外抬升（格）。
     * <p>eyelib 娘化模型普遍比原版箱子高，PatPat 默认取名牌附着点（随箱子/眼高）算出来偏低；
     * 这里在渲染层直接给定一个头顶 Y，不动碰撞箱、不建新实体。数值可按实测截图微调。
     */
    public static float HEAD_LIFT = 0.60f;
    /** 读不到模型骨骼时回退使用；能读到模型时，在模型头顶之上再留的手掌间隙（格）。 */
    public static float MODEL_TOP_MARGIN = 0.10f;
    /**
     * 模型分支下，从骨骼最高 pivot 再向下压的修正（格）。
     * <p>pivot 是骨头枢轴而非网格实际顶，取最高 pivot 当头顶会偏高；这里扣掉一截让手掌贴回头顶。
     * 数值按实测截图微调：越大手越低。
     */
    public static float MODEL_TOP_DROP = 0.18f;

    /** 最近一次算出的手部高度与来源（诊断用）。 */
    public static float lastHeadY = -1f;
    public static String lastHeadSource = "";

    /** 调用状态，便于在 latest.log 里区分：未加载 / 无摸头记录 / 已入队 / 反射异常。 */
    public enum Status {
        NOT_LOADED, FAILED_NO_PAT, RENDERED, INVOKE_ERROR
    }

    private static Boolean available;
    private static Method renderMethod;
    private static Class<?> vec3fClass;
    private static java.lang.reflect.Constructor<?> vec3fCtor;
    private static boolean errorLogged;

    private static Method peekComponent;
    private static Method getModelComponents;
    private static Method useBuiltInMethod;
    private static boolean renderDataResolved;
    private static Method modelGetModel;
    private static Method modelAllBones;
    private static Method bonePivot;
    private static Method vecY;
    private static boolean modelReflectResolved;

    private static Field patEntitiesField;
    private static Method pickMethod;
    private static Method patEntityGetEntity;
    private static Method getPatEntityMethod;
    private static Method expiredMethod;
    private static Method removePatEntityMethod;
    private static Method animationProgressMethod;
    private static boolean managerResolved;

    private PatPatBridge() {
    }

    private static Class<?> loadClass(String name) {
        ClassLoader[] candidates = new ClassLoader[]{
                Minecraft.class.getClassLoader(),
                Thread.currentThread().getContextClassLoader(),
                PatPatBridge.class.getClassLoader()
        };
        for (ClassLoader cl : candidates) {
            if (cl == null) {
                continue;
            }
            try {
                return Class.forName(name, false, cl);
            } catch (ClassNotFoundException ignored) {
                // 继续下一个候选。
            }
        }
        return null;
    }

    private static synchronized boolean ensureLoaded() {
        if (available != null) {
            return available;
        }
        available = false;
        try {
            Class<?> renderer = loadClass(RENDERER_CLASS);
            if (renderer == null) {
                CompatLog.LOG.warn("[PatPatCompat] 未能加载 PatPat 类：{}", RENDERER_CLASS);
                return false;
            }
            for (Method method : renderer.getDeclaredMethods()) {
                if (method.getName().equals("render") && method.getParameterCount() == 8) {
                    renderMethod = method;
                    break;
                }
            }
            Class<?> vec3f = loadClass(VEC3F_CLASS);
            if (vec3f != null) {
                vec3fClass = vec3f;
                vec3fCtor = vec3f.getConstructor(float.class, float.class, float.class);
            }
            if (renderMethod != null) {
                renderMethod.setAccessible(true);
                available = true;
                CompatLog.LOG.info("[PatPatCompat] 桥接就绪：反射命中 PatPatClientRenderer.render（Vec3f={}）", vec3fCtor != null);
            } else {
                CompatLog.LOG.warn("[PatPatCompat] PatPat 已加载，但未找到 8 参 render(...) 方法，签名可能已变更");
            }
        } catch (Throwable t) {
            CompatLog.LOG.warn("[PatPatCompat] 桥接初始化失败：{}: {}", t.getClass().getName(), t.getMessage());
        }
        return available;
    }

    /**
     * 判断渲染器是否属于 eyelib 自定义渲染器（沿父类链查找）。
     */
    public static boolean isEyelibRenderer(Object renderer) {
        if (renderer == null) {
            return false;
        }
        Class<?> cl = renderer.getClass();
        while (cl != null && cl != Object.class) {
            if (EYELIB_RENDERER_CLASS.equals(cl.getName())) {
                return true;
            }
            cl = cl.getSuperclass();
        }
        return false;
    }

    /** 渲染器类名（诊断用，沿父类链拼接）。 */
    public static String rendererName(Object renderer) {
        if (renderer == null) {
            return "<null>";
        }
        StringBuilder sb = new StringBuilder();
        Class<?> cl = renderer.getClass();
        while (cl != null && cl != Object.class) {
            if (sb.length() > 0) {
                sb.append(" -> ");
            }
            sb.append(cl.getName());
            cl = cl.getSuperclass();
        }
        return sb.toString();
    }

    /**
     * 反射查询实体是否挂了 eyelib 模型（RenderData 存在且模型组件非空）。
     *
     * @return -1 表示未查到 eyelib RenderData；>=0 表示模型组件数量
     */
    private static void resolveRenderData() {
        if (renderDataResolved) {
            return;
        }
        renderDataResolved = true;
        try {
            Class<?> dataClass = loadClass(RENDER_DATA_CLASS);
            if (dataClass != null) {
                for (Method m : dataClass.getDeclaredMethods()) {
                    if (m.getName().equals("peekComponent") && m.getParameterCount() == 1) {
                        peekComponent = m;
                    } else if (m.getName().equals("getModelComponents") && m.getParameterCount() == 0) {
                        getModelComponents = m;
                    } else if (m.getName().equals("isUseBuiltInRenderSystem") && m.getParameterCount() == 0) {
                        useBuiltInMethod = m;
                    }
                }
            }
        } catch (Throwable ignored) {
            // 解析失败按空处理。
        }
    }

    public static int eyelibModelCount(Entity entity) {
        try {
            resolveRenderData();
            if (peekComponent == null || getModelComponents == null) {
                return -1;
            }
            Object data = peekComponent.invoke(null, entity);
            if (data == null) {
                return 0;
            }
            Object components = getModelComponents.invoke(data);
            if (components instanceof List) {
                return ((List<?>) components).size();
            }
            return 0;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 读实体 eyelib RenderData 的内置渲染标志；null 表示未查到 RenderData。 */
    public static Boolean useBuiltIn(Entity entity) {
        try {
            resolveRenderData();
            if (peekComponent == null || useBuiltInMethod == null) {
                return null;
            }
            Object data = peekComponent.invoke(null, entity);
            if (data == null) {
                return null;
            }
            if (useBuiltInMethod == null) {
                return null;
            }
            return (Boolean) useBuiltInMethod.invoke(data);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 懒解析 Model / Bone / Vector3fc 反射句柄。 */
    private static void resolveModelReflect() {
        if (modelReflectResolved) {
            return;
        }
        modelReflectResolved = true;
        try {
            Class<?> comp = loadClass("io.github.tt432.eyelib.capability.component.ModelComponent");
            if (comp != null) {
                for (Method m : comp.getDeclaredMethods()) {
                    if (m.getName().equals("getModel") && m.getParameterCount() == 0) {
                        modelGetModel = m;
                        m.setAccessible(true);
                        break;
                    }
                }
            }
            Class<?> model = loadClass("io.github.tt432.eyelib.model.Model");
            if (model != null) {
                for (Method m : model.getDeclaredMethods()) {
                    if (m.getName().equals("allBones") && m.getParameterCount() == 0) {
                        modelAllBones = m;
                        m.setAccessible(true);
                        break;
                    }
                }
            }
            Class<?> bone = loadClass("io.github.tt432.eyelib.model.Model$Bone");
            if (bone != null) {
                for (Method m : bone.getDeclaredMethods()) {
                    if (m.getName().equals("pivot") && m.getParameterCount() == 0) {
                        bonePivot = m;
                        m.setAccessible(true);
                        break;
                    }
                }
            }
            Class<?> vec = loadClass("org.joml.Vector3fc");
            if (vec != null) {
                for (Method m : vec.getDeclaredMethods()) {
                    if (m.getName().equals("y") && m.getParameterCount() == 0) {
                        vecY = m;
                        m.setAccessible(true);
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
            // 反射句柄缺失时按回退高度处理。
        }
    }

    /**
     * 读模型自身所有骨头 pivot 的最高 Y（脚锚定，模型单位≈格）作为头顶参考；
     * 读不到返回 -1，由调用方回退到「箱子高度 + 抬升值」。
     */
    private static float modelHeadTop(Entity entity) {
        resolveRenderData();
        resolveModelReflect();
        if (peekComponent == null || getModelComponents == null || modelGetModel == null
                || modelAllBones == null || bonePivot == null || vecY == null) {
            return -1f;
        }
        try {
            Object data = peekComponent.invoke(null, entity);
            if (data == null) {
                return -1f;
            }
            Object components = getModelComponents.invoke(data);
            if (!(components instanceof List<?> list)) {
                return -1f;
            }
            float maxY = -1f;
            for (Object comp : list) {
                if (comp == null) {
                    continue;
                }
                Object model = modelGetModel.invoke(comp);
                if (model == null) {
                    continue;
                }
                Object bones = modelAllBones.invoke(model);
                if (!(bones instanceof Map<?, ?> map)) {
                    continue;
                }
                for (Object bone : map.values()) {
                    if (bone == null) {
                        continue;
                    }
                    Object pivot = bonePivot.invoke(bone);
                    if (pivot == null) {
                        continue;
                    }
                    Object y = vecY.invoke(pivot);
                    if (y instanceof Number n) {
                        float v = n.floatValue();
                        if (v > maxY) {
                            maxY = v;
                        }
                    }
                }
            }
            return maxY;
        } catch (Throwable t) {
            return -1f;
        }
    }

    private static void resolveManager() {
        if (managerResolved) {
            return;
        }
        managerResolved = true;
        try {
            Class<?> manager = loadClass(MANAGER_CLASS);
            if (manager == null) {
                return;
            }
            for (Field f : manager.getDeclaredFields()) {
                if (f.getName().equals("PAT_ENTITIES")) {
                    f.setAccessible(true);
                    patEntitiesField = f;
                }
            }
            for (Method m : manager.getDeclaredMethods()) {
                if (m.getName().equals("getPatEntityFromHitResult") && m.getParameterCount() == 0) {
                    m.setAccessible(true);
                    pickMethod = m;
                } else if (m.getName().equals("getPatEntity") && m.getParameterCount() == 1) {
                    m.setAccessible(true);
                    getPatEntityMethod = m;
                } else if (m.getName().equals("expired") && m.getParameterCount() == 2) {
                    m.setAccessible(true);
                    expiredMethod = m;
                } else if (m.getName().equals("removePatEntity") && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].getName().endsWith("PatEntity")) {
                    m.setAccessible(true);
                    removePatEntityMethod = m;
                } else if (m.getName().equals("getAnimationProgress") && m.getParameterCount() == 2) {
                    m.setAccessible(true);
                    animationProgressMethod = m;
                }
            }
        } catch (Throwable ignored) {
            // 探测失败按空处理。
        }
    }

    /** 反射取实体当前的 PatPat 记录；无记录返回 null。 */
    private static Object getPatEntityRef(LivingEntity living) {
        resolveManager();
        if (getPatEntityMethod == null) {
            return null;
        }
        try {
            return getPatEntityMethod.invoke(null, living);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 反射判断记录动画是否已过期。 */
    private static boolean expiredRef(Object patEntity, float tickDelta) {
        if (expiredMethod == null || patEntity == null) {
            return false;
        }
        try {
            return (Boolean) expiredMethod.invoke(null, patEntity, tickDelta);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 反射调用 {@code getAnimationProgress}：推进贴图帧并返回拍动权重（1=抬手，中段下俯）。
     * 不调它的话，传了显式偏移的 render 不会走动画分支，帧会停在第 0 帧、没有拍动。
     */
    private static float animationWeight(Object patEntity, float tickDelta) {
        if (animationProgressMethod == null || patEntity == null) {
            return 1f;
        }
        try {
            Object w = animationProgressMethod.invoke(null, patEntity, tickDelta);
            return w instanceof Number n ? n.floatValue() : 1f;
        } catch (Throwable t) {
            return 1f;
        }
    }

    /**
     * 复刻 PatPat 的 {@code scaleEntityIfPatted}：按拍动权重把模型 Y 压扁（拍头时下蹲感）。
     * <p>娘化实体绕过原版 / GeckoLib 渲染链，PatPat 自家的压缩钩子收不到；这里在漏斗入口补压。
     * 注意顺序：要先排手（手部姿态是请求时拷贝的快照），再压模型栈，避免手被一起压扁。
     */
    private static void squashModel(LivingEntity living, PoseStack stack, float partialTick) {
        Object patEntity = getPatEntityRef(living);
        if (patEntity == null) {
            return;
        }
        if (expiredRef(patEntity, partialTick)) {
            removePatEntityRef(patEntity);
            return;
        }
        float weight = animationWeight(patEntity, partialTick);
        if (weight < 0.999f) {
            stack.scale(1.0f, weight, 1.0f);
        }
    }

    /** 反射移除记录。 */
    private static void removePatEntityRef(Object patEntity) {
        if (removePatEntityMethod == null || patEntity == null) {
            return;
        }
        try {
            removePatEntityMethod.invoke(null, patEntity);
        } catch (Throwable ignored) {
            // 清理失败忽略。
        }
    }

    /** 快照 PatPat 管理器当前摸头记录：数量 + 每条 UUID/名称。 */
    public static String managerSnapshot() {
        resolveManager();
        try {
            if (patEntitiesField == null) {
                return "manager-map-unresolved";
            }
            Object map = patEntitiesField.get(null);
            if (!(map instanceof Map)) {
                return "map-not-map";
            }
            Map<?, ?> entries = (Map<?, ?>) map;
            StringBuilder sb = new StringBuilder("size=").append(entries.size());
            for (Object value : entries.values()) {
                if (patEntityGetEntity == null) {
                    for (Method m : value.getClass().getDeclaredMethods()) {
                        if (m.getName().equals("getEntity") && m.getParameterCount() == 0) {
                            m.setAccessible(true);
                            patEntityGetEntity = m;
                            break;
                        }
                    }
                }
                String who = "?";
                if (patEntityGetEntity != null) {
                    Object entity = patEntityGetEntity.invoke(value);
                    if (entity instanceof Entity e) {
                        who = shortEntity(e);
                    }
                }
                sb.append(" [").append(who).append("]");
            }
            return sb.toString();
        } catch (Throwable t) {
            return "map-error:" + t.getClass().getSimpleName();
        }
    }

    /** 复现 PatPat 自身拾取判定，返回准星当前命中的实体类型；未命中返回 null。 */
    public static String probePick() {
        resolveManager();
        try {
            if (pickMethod == null) {
                return "pick-unresolved";
            }
            Object hit = pickMethod.invoke(null);
            if (hit == null) {
                return "null";
            }
            if (hit instanceof Entity e) {
                return shortEntity(e);
            }
            return "non-entity";
        } catch (Throwable t) {
            return "pick-error:" + t.getClass().getSimpleName();
        }
    }

    /** 读原版射线当前目标（Minecraft.crosshairPickEntity / hitResult），用于和 PatPat 拾取对比。 */
    public static String vanillaTarget() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.level == null) {
                return "no-level";
            }
            HitResult hr = mc.hitResult;
            String type = hr == null ? "null" : hr.getType().name();
            Entity v = mc.crosshairPickEntity;
            if (v == null) {
                return "vanilla=" + type + "/null";
            }
            return "vanilla=" + type + "/" + shortEntity(v);
        } catch (Throwable t) {
            return "vanilla-error:" + t.getClass().getSimpleName();
        }
    }

    /**
     * 列出视野内所有 LivingEntity（不只娘化），带 modelCount/内置渲染标志/相机坐标，
     * 用于 unambiguous 定位哪个 UUID 是娘化、名牌贴在谁头上。
     */
    public static String nearbyModeled() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.level == null) {
                return "no-level";
            }
            List<String> out = new ArrayList<>();
            for (Entity e : mc.level.entitiesForRendering()) {
                if (!(e instanceof LivingEntity)) {
                    continue;
                }
                String dist = mc.player == null ? "?" : String.format("%.1f", mc.player.distanceTo(e));
                int modelCount = eyelibModelCount(e);
                Boolean builtIn = useBuiltIn(e);
                String bi = builtIn == null ? "?" : String.valueOf(builtIn);
                out.add(shortEntity(e) + " mc=" + modelCount + " bi=" + bi + " d=" + dist
                        + " bb=" + String.format("%.2f", e.getBbHeight())
                        + " eye=" + String.format("%.2f", e.getEyeHeight())
                        + " inv=" + e.isInvisible() + " cam=" + cameraRelative(e));
            }
            return out.isEmpty() ? "none" : String.join(" ; ", out);
        } catch (Throwable t) {
            return "nearby-error:" + t.getClass().getSimpleName();
        }
    }

    private static String shortEntity(Entity e) {
        String name = e.getName().getString();
        return e.getType().getDescriptionId() + "/" + e.getUUID() + "/name=" + name;
    }

    /**
     * 反射快照 PatPat 特征渲染队列（drain 前）。
     * 每条输出：贴图、矩阵平移（视图空间，相机相对）、provider 是否为空。
     * 用于判断补排的手势请求是否真在队列里、矩阵是否落到实体附近。
     */
    public static String queueSnapshot() {
        try {
            Class<?> feature = loadClass(FEATURE_CLASS);
            if (feature == null) {
                return "feature-unresolved";
            }
            Method getInstance = feature.getMethod("getInstance");
            Object instance = getInstance.invoke(null);
            Field reqField = feature.getField("requests");
            Object reqs = reqField.get(instance);
            if (!(reqs instanceof List<?> list) || list.isEmpty()) {
                return "empty";
            }
            StringBuilder sb = new StringBuilder("count=").append(list.size())
                    .append(" headY=").append(fmt(lastHeadY)).append("/").append(lastHeadSource);
            for (Object r : list) {
                Object texture = call0(r, "texture");
                Object provider = call0(r, "provider");
                Object pose = call0(r, "poseStack");
                Object matrix = call0(pose, "pose");
                Object x1 = call0(r, "x1");
                Object y1 = call0(r, "y1");
                Object x2 = call0(r, "x2");
                Object y2 = call0(r, "y2");
                Object z = call0(r, "z");
                Object light = call0(r, "light");
                sb.append(" | [tex=").append(texture)
                        .append(" t=").append(translationOf(matrix))
                        .append(" quad=(").append(x1).append(',').append(y1).append(',')
                        .append(x2).append(',').append(y2).append(",z=").append(z).append(')')
                        .append(" light=").append(light)
                        .append(" prov=").append(provider == null ? "null" : "set")
                        .append(']');
            }
            return sb.toString();
        } catch (Throwable t) {
            return "queue-error:" + t.getClass().getSimpleName() + ":" + t.getMessage();
        }
    }

    /** 读矩阵平移；字段在 JOML 中是包级私有，统一走 getTranslation。 */
    private static String translationOf(Object matrix) {
        if (matrix == null) {
            return "null-mat";
        }
        try {
            org.joml.Matrix4f m = (org.joml.Matrix4f) matrix;
            org.joml.Vector3f v = m.getTranslation(new org.joml.Vector3f());
            return fmt(v.x) + "," + fmt(v.y) + "," + fmt(v.z);
        } catch (Throwable c) {
            return "mat-class=" + matrix.getClass().getName();
        }
    }

    /** 实体相对相机的视图空间位置（与队列矩阵平移对照用）。 */
    public static String cameraRelative(Entity e) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.level == null || mc.gameRenderer == null) {
                return "no-camera";
            }
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            Vec3 p = e.position();
            return String.format("%.2f,%.2f,%.2f", p.x - cam.x, p.y - cam.y, p.z - cam.z);
        } catch (Throwable t) {
            return "cr-error:" + t.getClass().getSimpleName();
        }
    }

    private static Object call0(Object target, String methodName) throws ReflectiveOperationException {
        Method m = target.getClass().getMethod(methodName);
        return m.invoke(target);
    }

    private static String fmt(float v) {
        return String.format("%.2f", v);
    }

    /**
     * 反射构造 PatPat {@code Vec3f} 作为显式抬头偏移；拿不到构造器时返回 null，退回 PatPat 默认高度。
     * <p>基础高度优先取模型头顶，回退箱子高度；再乘上拍动权重（复刻 vanilla
     * {@code 基础高度 × 进度权重 + 0.11}），保留手拍下→抬起的上下动作。X/Z 置 0（居中）。
     *
     * @param weight {@link #animationWeight} 返回的拍动权重（1=抬手，中段下俯）
     */
    private static Object headOffset(LivingEntity entity, float weight) {
        if (vec3fClass == null || vec3fCtor == null) {
            return null;
        }
        try {
            float modelTop = modelHeadTop(entity);
            float base;
            if (modelTop > 0f) {
                base = modelTop - MODEL_TOP_DROP + MODEL_TOP_MARGIN;
                lastHeadSource = "model";
            } else {
                base = entity.getDimensions(Pose.STANDING).height() + HEAD_LIFT;
                lastHeadSource = "box";
            }
            float headY = base * weight + 0.11f;
            lastHeadY = headY;
            return vec3fCtor.newInstance(0f, headY, 0f);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 在 eyelib/dokimobs 接管的实体上补排 PatPat 摸头手势。
     *
     * @param entity      被摸的生物
     * @param stack       实体当前姿态栈（RenderLivingEvent.Pre 提供）
     * @param provider    顶点缓冲源
     * @param partialTick 部分 tick
     * @param light       打包光照坐标
     * @return 调用状态，便于诊断
     */
    public static Status renderHand(LivingEntity entity, PoseStack stack, MultiBufferSource provider,
                                    float partialTick, int light) {
        if (!ensureLoaded() || renderMethod == null) {
            return Status.NOT_LOADED;
        }
        // 娘化实体走不到原版链路里的过期清理，这里复刻：过期即移除记录，避免残留手势与正弦抖动。
        Object patEntity = getPatEntityRef(entity);
        if (patEntity == null) {
            return Status.FAILED_NO_PAT;
        }
        if (expiredRef(patEntity, partialTick)) {
            removePatEntityRef(patEntity);
            return Status.FAILED_NO_PAT;
        }
        // 先推进贴图帧并取拍动权重：传了显式偏移后 render 内部不会再调 getAnimationProgress，
        // 不在这里补一下，帧会停在第 0 帧、手也没有上下拍动。
        float weight = animationWeight(patEntity, partialTick);
        try {
            Quaternionf rotation = Minecraft.getInstance().getEntityRenderDispatcher().camera.rotation();
            // render(PoseStack, Quaternionf, PatEntity, Entity, Vec3f, float, int, MultiBufferSource)
            // PatEntity 传 null，由 PatPat 内部按实体自行查询摸头记录；
            // Vec3f 给显式抬头偏移（只作用于走 eyelib 漏斗的娘化实体，原版链路不经这里）。
            Object offset = headOffset(entity, weight);
            Object result = renderMethod.invoke(null, stack, rotation, null, entity, offset, partialTick, light, provider);
            if (result == null) {
                return Status.RENDERED;
            }
            String name = result.toString();
            if ("FAILED".equals(name)) {
                return Status.FAILED_NO_PAT;
            }
            return Status.RENDERED;
        } catch (Throwable t) {
            if (!errorLogged) {
                errorLogged = true;
                CompatLog.LOG.warn("[PatPatCompat] 反射调用 render 失败：{}: {}", t.getClass().getName(), t.getMessage());
                if (t.getCause() != null) {
                    CompatLog.LOG.warn("[PatPatCompat] 根因：{}: {}", t.getCause().getClass().getName(), t.getCause().getMessage());
                }
            }
            return Status.INVOKE_ERROR;
        }
    }

    /**
     * 从 eyelib {@code RenderEntityParams} 记录里提取渲染上下文，复用 {@link #renderHand} 补排手势。
     * <p>
     * 娘化模型由 eyelib 自有漏斗 {@code EntityRenderOrchestrator.renderEntityFromParams} 绘制，
     * 不经过原版 {@code EntityRenderer.render}，PatPat 自家 mixin 钩子在那里失效；这里在漏斗入口兜底。
     * 全程反射读取参数记录，编译期不依赖 eyelib / PatPat 类型。
     *
     * @param paramsRecord eyelib {@code RenderEntityParams} 记录实例
     * @return 调用状态；实体不是 LivingEntity 时返回 null（跳过）
     */
    public static Status queueHandFromEyelibParams(Object paramsRecord) {
        if (paramsRecord == null || !ensureLoaded()) {
            return Status.NOT_LOADED;
        }
        try {
            Object entity = call0(paramsRecord, "entity");
            Object poseStack = call0(paramsRecord, "poseStack");
            Object provider = call0(paramsRecord, "multiBufferSource");
            Object light = call0(paramsRecord, "packedLight");
            Object partial = call0(paramsRecord, "partialTick");
            if (!(entity instanceof LivingEntity living)) {
                return null;
            }
            // 只给真正走 eyelib 内置渲染系统的实体补排；普通原版生物由 PatPat 自家原版链路处理，
            // 避免重复画手。注意：挂了模型组件但未启用内置渲染（bi=false）的实体不算娘化实体。
            Boolean builtIn = useBuiltIn(living);
            if (builtIn != Boolean.TRUE) {
                return null;
            }
            float partialTick = partial instanceof Number n ? n.floatValue() : 0f;
            int packedLight = light instanceof Number n ? n.intValue() : 0;
            // 先排手（手部姿态在请求时拷贝快照），再压模型栈，避免手被一起压扁。
            Status status = renderHand(living, (PoseStack) poseStack, (MultiBufferSource) provider, partialTick, packedLight);
            if (poseStack instanceof PoseStack ps) {
                squashModel(living, ps, partialTick);
            }
            return status;
        } catch (Throwable t) {
            if (!errorLogged) {
                errorLogged = true;
                CompatLog.LOG.warn("[PatPatCompat] 漏斗补排失败：{}: {}", t.getClass().getName(), t.getMessage());
            }
            return Status.INVOKE_ERROR;
        }
    }
}
