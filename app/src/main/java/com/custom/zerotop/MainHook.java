package com.custom.zerotop;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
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

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        if ("android".equals(lpparam.packageName) || "com.android.systemui".equals(lpparam.packageName)) {
            return;
        }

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

        XposedHelpers.findAndHookMethod(WindowInsets.class, "getDisplayCutout", XC_MethodReplacement.returnConstant(null));
        XposedHelpers.findAndHookMethod(WindowInsets.class, "getSystemWindowInsetTop", XC_MethodReplacement.returnConstant(0));
        XposedHelpers.findAndHookMethod(WindowInsets.class, "getStableInsetTop", XC_MethodReplacement.returnConstant(0));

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

        XC_MethodHook windowForceHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                Activity activity = (Activity) param.thisObject;
                Window window = activity.getWindow();
                if (window == null) return;

                WindowManager.LayoutParams lp = window.getAttributes();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                }
                window.setAttributes(lp);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    window.setDecorFitsSystemWindows(false);
                    WindowInsetsController controller = window.getInsetsController();
                    if (controller != null) {
                        controller.hide(WindowInsets.Type.statusBars());
                        controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    }
                }
            }
        };

        XposedHelpers.findAndHookMethod(Activity.class, "onCreate", Bundle.class, windowForceHook);
        XposedHelpers.findAndHookMethod(Activity.class, "onResume", windowForceHook);
    }
}
