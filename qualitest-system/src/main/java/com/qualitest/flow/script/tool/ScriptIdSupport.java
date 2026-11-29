package com.qualitest.flow.script.tool;

import cn.hutool.core.util.IdUtil;
import org.graalvm.polyglot.Value;

import java.security.SecureRandom;
import java.util.UUID;

import static com.qualitest.flow.script.ScriptArgs.requireArgs;

/**
 * 脚本 ID 生成原语：uuid / snowflake / 定长随机串，供 ctx 与 api 共用。
 */
public final class ScriptIdSupport {

    /** 定长随机串允许的最大长度 */
    public static final int MAX_LENGTH = 256;

    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final char[] ALNUM =
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private ScriptIdSupport() {
    }

    /** 生成带横线的 UUID 字符串 */
    public static String uuid() {
        return UUID.randomUUID().toString();
    }

    /** 生成与平台主键同形的雪花 ID 十进制字符串 */
    public static String snowflake() {
        return String.valueOf(IdUtil.getSnowflakeNextId());
    }

    /**
     * 生成长度为 {@code length} 的小写 hex 串。
     *
     * @param length 1..{@link #MAX_LENGTH}
     */
    public static String randomHex(int length) {
        checkLength(length, "randomHex");
        char[] out = new char[length];
        for (int i = 0; i < length; i++) {
            out[i] = HEX[RANDOM.nextInt(HEX.length)];
        }
        return new String(out);
    }

    /**
     * 生成长度为 {@code length} 的字母数字串（0-9A-Za-z）。
     *
     * @param length 1..{@link #MAX_LENGTH}
     */
    public static String randomAlnum(int length) {
        checkLength(length, "randomAlnum");
        char[] out = new char[length];
        for (int i = 0; i < length; i++) {
            out[i] = ALNUM[RANDOM.nextInt(ALNUM.length)];
        }
        return new String(out);
    }

    /**
     * 从脚本参数解析定长长度：须为整数且落在 1..{@link #MAX_LENGTH}。
     *
     * @param name 函数名，用于报错
     */
    public static int requireLength(Value[] args, String name) {
        requireArgs(args, 1, name);
        Value v = args[0];
        long raw;
        if (v.isNumber()) {
            double d = v.asDouble();
            raw = (long) d;
            if (d != (double) raw || !v.fitsInLong()) {
                throw new IllegalArgumentException(name + " 长度须为整数");
            }
        } else if (v.isString()) {
            String text = v.asString().trim();
            try {
                raw = Long.parseLong(text);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(name + " 长度须为整数");
            }
        } else {
            Object java = v.isNull() ? null : v.as(Object.class);
            if (java instanceof Number n) {
                double d = n.doubleValue();
                raw = n.longValue();
                if (d != (double) raw) {
                    throw new IllegalArgumentException(name + " 长度须为整数");
                }
            } else {
                throw new IllegalArgumentException(name + " 长度须为整数");
            }
        }
        if (raw < Integer.MIN_VALUE || raw > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(name + " 长度须在 1.." + MAX_LENGTH);
        }
        return checkLength((int) raw, name);
    }

    private static int checkLength(int length, String name) {
        if (length < 1 || length > MAX_LENGTH) {
            throw new IllegalArgumentException(name + " 长度须在 1.." + MAX_LENGTH);
        }
        return length;
    }
}
