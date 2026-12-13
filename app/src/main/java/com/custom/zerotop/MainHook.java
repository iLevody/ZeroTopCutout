package com.custom.zerotop;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    private static void enforceHideStatusBar(Window window) {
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

        XC_MethodHook activityHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                Activity activity = (Activity) param.thisObject;
                Window window = activity.getWindow();
                enforceHideStatusBar(window);

                if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    View decorView = window.getDecorView();
                    if (decorView != null && decorView.getTag(0x7f009999) == null) {
                        decorView.setTag(0x7f009999, Boolean.TRUE);
                        decorView.setOnApplyWindowInsetsListener((v, insets) -> {
                            if (insets.isVisible(WindowInsets.Type.statusBars())) {
                                enforceHideStatusBar(window);
                            }
                            return v.onApplyWindowInsets(insets);
                        });
                    }
                }
            }
        };

        XposedHelpers.findAndHookMethod(Activity.class, "onCreate", Bundle.class, activityHook);
        XposedHelpers.findAndHookMethod(Activity.class, "onResume", activityHook);
        XposedHelpers.findAndHookMethod(Activity.class, "onWindowFocusChanged", boolean.class, activityHook);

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
