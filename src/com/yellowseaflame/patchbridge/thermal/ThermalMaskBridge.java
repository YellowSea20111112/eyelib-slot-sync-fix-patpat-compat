package com.yellowseaflame.patchbridge.thermal;

import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * 反射读取 TACZ 热成像瞄具当前是否处于收集状态。
 * <p>
 * 旁路只在热成像真正开启（开镜、第一人称、热成像瞄具、收集期）时才往缓冲源补写轮廓顶点；
 * 平时该判断恒为 false，旁路零开销。TACZ 未安装或类结构对不上时按未激活处理，不抛
 * NoClassDefFoundError。
 */
public final class ThermalMaskBridge {

    private static final String RENDERER_CLASS = "com.tacz.guns.client.renderer.scope.ScopeThermalRenderer";

    private static final Logger LOG = LoggerFactory.getLogger("patchbridge-thermal");

    private static Boolean resolved;
    private static Method enabledMethod;
    private static Field collectingField;

    private ThermalMaskBridge() {
    }

    private static Class<?> loadClass(String name) {
        ClassLoader[] candidates = new ClassLoader[]{
                Minecraft.class.getClassLoader(),
                Thread.currentThread().getContextClassLoader(),
                ThermalMaskBridge.class.getClassLoader()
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

    private static synchronized void ensureResolved() {
        if (resolved != null) {
            return;
        }
        resolved = Boolean.FALSE;
        try {
            Class<?> clazz = loadClass(RENDERER_CLASS);
            if (clazz == null) {
                return;
            }
            enabledMethod = clazz.getMethod("enabled");
            enabledMethod.setAccessible(true);
            try {
                collectingField = clazz.getDeclaredField("collecting");
                collectingField.setAccessible(true);
            } catch (NoSuchFieldException ignored) {
                collectingField = null;
            }
            resolved = Boolean.TRUE;
            LOG.info("[ThermalCompat] 旁路桥接就绪：enabled 方法命中，collecting 字段={}", collectingField != null);
        } catch (Throwable t) {
            enabledMethod = null;
            collectingField = null;
            LOG.warn("[ThermalCompat] 旁路桥接解析失败：{}: {}", t.getClass().getName(), t.getMessage());
        }
    }

    /**
     * @return true 表示当前应处于热成像 mask 收集阶段，旁路允许补写轮廓顶点。
     */
    public static boolean isActive() {
        ensureResolved();
        if (resolved == null || !resolved || enabledMethod == null) {
            return false;
        }
        try {
            boolean on = (Boolean) enabledMethod.invoke(null);
            if (!on) {
                return false;
            }
            if (collectingField != null) {
                boolean collecting = collectingField.getBoolean(null);
                if (!collecting) {
                    return false;
                }
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
