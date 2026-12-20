package com.yellowseaflame.patchbridge.patpat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 兼容层诊断日志。统一 logger，便于在 latest.log 里定位事件是否触发、
 * 取消状态、反射结果与异常原因。
 */
public final class CompatLog {
    public static final Logger LOG = LoggerFactory.getLogger("patchbridge-patpat");

    private CompatLog() {
    }
}
