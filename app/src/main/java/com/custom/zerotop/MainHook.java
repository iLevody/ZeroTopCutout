package com.custom.zerotop;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.view.DisplayCutout;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    private static void applyFirstVersionStyle(Window window) {
        if (window == null) return;

        WindowManager.LayoutParams lp = window.getAttributes();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        window.setAttributes(lp);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars());
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        if ("android".equals(lpparam.packageName) ||
            "com.android.systemui".equals(lpparam.packageName) ||
            lpparam.packageName.startsWith("com.android.providers.")) {
            return;
        }

        // 1. 状态栏高度资源彻底归零（第一版核心逻辑）
        XC_MethodHook zeroDimenHook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                int id = (int) param.args[0];
                if (id != 0) {
                    try {
                        Resources res = (Resources) param.thisObject;
                        String name = res.getResourceEntryName(id);
                        if ("status_bar_height".equals(name) ||
                            "status_bar_height_portrait".equals(name) ||
                            "status_bar_height_landscape".equals(name)) {
                            param.setResult(0);
                        }
                    } catch (Throwable ignored) {}
                }
            }
        };
        XposedHelpers.findAndHookMethod(Resources.class, "getDimensionPixelSize", int.class, zeroDimenHook);
        XposedHelpers.findAndHookMethod(Resources.class, "getDimensionPixelOffset", int.class, zeroDimenHook);
        XposedHelpers.findAndHookMethod(Resources.class, "getDimension", int.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                int id = (int) param.args[0];
                if (id != 0) {
                    try {
                        Resources res = (Resources) param.thisObject;
                        if ("status_bar_height".equals(res.getResourceEntryName(id))) {
                            param.setResult(0f);
                        }
                    } catch (Throwable ignored) {}
                }
            }
        });

        // 2. 屏蔽挖孔区域与所有旧版顶部 Inset
        XposedHelpers.findAndHookMethod(WindowInsets.class, "getDisplayCutout", XC_MethodReplacement.returnConstant(null));
        XposedHelpers.findAndHookMethod(WindowInsets.class, "getSystemWindowInsetTop", XC_MethodReplacement.returnConstant(0));
        XposedHelpers.findAndHookMethod(WindowInsets.class, "getStableInsetTop", XC_MethodReplacement.returnConstant(0));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            XposedHelpers.findAndHookMethod(DisplayCutout.class, "getSafeInsetTop", XC_MethodReplacement.returnConstant(0));
            XposedHelpers.findAndHookMethod(DisplayCutout.class, "getBoundingRectTop", XC_MethodReplacement.returnConstant(new android.graphics.Rect(0, 0, 0, 0)));
        }

        // 3. Android 11+ Insets 顶部数值归零（保持输入法底部高度不动）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            XC_MethodHook insetsHook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                    int typeMask = (int) param.args[0];
                    int targetMask = WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout();
                    if ((typeMask & targetMask) != 0) {
                        Insets orig = (Insets) param.getResult();
                        if (orig != null && orig.top > 0) {
                            param.setResult(Insets.of(orig.left, 0, orig.right, orig.bottom));
                        }
                    }
                }
            };
            XposedHelpers.findAndHookMethod(WindowInsets.class, "getInsets", int.class, insetsHook);
            XposedHelpers.findAndHookMethod(WindowInsets.class, "getInsetsIgnoringVisibility", int.class, insetsHook);
        }

        // 4. Activity 启动、恢复、切换焦点时强制沉浸（不触碰 DecorView 监听器）
        XC_MethodHook activityHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                Activity activity = (Activity) param.thisObject;
                applyFirstVersionStyle(activity.getWindow());
            }
        };
        XposedHelpers.findAndHookMethod(Activity.class, "onCreate", Bundle.class, activityHook);
        XposedHelpers.findAndHookMethod(Activity.class, "onResume", activityHook);
        XposedHelpers.findAndHookMethod(Activity.class, "onWindowFocusChanged", boolean.class, activityHook);

        // 5. 阻止应用/输入法在切页或搜索时主动把状态栏图标重新唤起
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            XposedHelpers.findAndHookMethod(
                "android.view.InsetsController",
                lpparam.classLoader,
                "show",
                int.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                        int types = (int) param.args[0];
                        int statusBarType = WindowInsets.Type.statusBars();
                        if ((types & statusBarType) != 0) {
                            int remaining = types & ~statusBarType;
                            if (remaining == 0) {
                                param.setResult(null);
                            } else {
                                param.args[0] = remaining;
                            }
                        }
                    }
                }
            );
        }
    }
}
