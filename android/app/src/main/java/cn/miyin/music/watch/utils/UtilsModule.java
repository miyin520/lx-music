package cn.miyin.music.watch.utils;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Rect;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import androidx.core.app.LocaleManagerCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.content.FileProvider;
import androidx.core.os.LocaleListCompat;

import com.facebook.react.bridge.Arguments;
import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.ReactContextBaseJavaModule;
import com.facebook.react.bridge.ReactMethod;
import com.facebook.react.bridge.WritableArray;
import com.facebook.react.bridge.WritableMap;
import com.facebook.react.bridge.WritableNativeArray;

import java.io.File;
import java.util.Locale;
import java.util.Objects;

public class UtilsModule extends ReactContextBaseJavaModule {
  private final ReactApplicationContext reactContext;

  private int listenerCount = 0;

  UtilsEvent utilsEvent;

  UtilsModule(ReactApplicationContext reactContext) {
    super(reactContext);
    this.reactContext = reactContext;
    utilsEvent = new UtilsEvent(reactContext);
    registerScreenBroadcastReceiver();
  }

  @Override
  public String getName() {
    return "UtilsModule";
  }

  @ReactMethod
  public void addListener(String eventName) {
    if (listenerCount == 0) {
      // Set up any upstream listeners or background tasks as necessary
    }

    listenerCount += 1;
  }

  @ReactMethod
  public void removeListeners(Integer count) {
    listenerCount -= count;
    if (listenerCount == 0) {
      // Remove upstream listeners, stop unnecessary background tasks
    }
  }

  private void registerScreenBroadcastReceiver() {
    final IntentFilter theFilter = new IntentFilter();
    /** System Defined Broadcast */
    theFilter.addAction(Intent.ACTION_SCREEN_ON);
    theFilter.addAction(Intent.ACTION_SCREEN_OFF);

    BroadcastReceiver screenOnOffReceiver = new BroadcastReceiver() {
      @Override
      public void onReceive(Context context, Intent intent) {
        String strAction = intent.getAction();

        WritableMap params = Arguments.createMap();

        switch (Objects.requireNonNull(strAction)) {
          case Intent.ACTION_SCREEN_OFF:

            params.putString("state", "OFF");
            utilsEvent.sendEvent(utilsEvent.SCREEN_STATE, params);
            break;
          case Intent.ACTION_SCREEN_ON:
            params.putString("state", "ON");
            utilsEvent.sendEvent(utilsEvent.SCREEN_STATE, params);
            break;
        }
      }
    };

    reactContext.registerReceiver(screenOnOffReceiver, theFilter);
  }

  /**
   * 全面屏（沉浸式）：隐藏状态栏 + 手势条/导航栏。
   *
   * 用老的 SYSTEM_UI_FLAG 那套：从 API 19 到 14 都还能用，
   * 新 API（WindowInsetsController）在部分老 ROM 上反而没有实现。
   * IMMERSIVE_STICKY 保证用户从边缘划出后过一会儿自动隐藏。
   */
  private static final String SP_NAME = "watch_ui";
  private static final String SP_FULLSCREEN = "fullscreen";
  /** 全面屏开关的当前状态，供窗口重新获得焦点时恢复 */
  private static boolean fullscreenEnabled = false;
  private static boolean fullscreenLoaded = false;

  /** 从 SharedPreferences 恢复开关（进程重启后 JS 还没起来也能先按上次的状态设好） */
  private static void loadFullscreenFlag(Activity activity) {
    if (fullscreenLoaded || activity == null) return;
    fullscreenLoaded = true;
    try {
      fullscreenEnabled = activity.getSharedPreferences(SP_NAME, Context.MODE_PRIVATE)
        .getBoolean(SP_FULLSCREEN, false);
    } catch (Throwable ignored) {
    }
  }

  /**
   * 底部手势条 / 导航栏高度（dp）。
   * 用 WindowInsetsCompat 读，比「屏幕高 − 窗口高」可靠（后者在 edge-to-edge 下恒为 0，
   * 结果就是播放页最下面一行被系统条压住）。
   */
  @ReactMethod(isBlockingSynchronousMethod = true)
  public double getNavigationBarInset() {
    try {
      if (Build.VERSION.SDK_INT < 23) return 0;
      Activity activity = reactContext.getCurrentActivity();
      if (activity == null) return 0;
      android.view.View decor = activity.getWindow().getDecorView();
      android.view.WindowInsets raw = decor.getRootWindowInsets();
      if (raw == null) return 0;
      WindowInsetsCompat insets = WindowInsetsCompat.toWindowInsetsCompat(raw, decor);
      int px = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
      float density = reactContext.getResources().getDisplayMetrics().density;
      if (density <= 0) density = 1;
      return px / density;
    } catch (Throwable e) {
      return 0;
    }
  }

  /** 只在开关打开时才重设系统栏（焦点变化时用，避免无谓地动窗口） */
  public static void applyFullscreenIfEnabled(final Activity activity) {
    if (activity == null) return;
    loadFullscreenFlag(activity);
    if (!fullscreenEnabled) return;
    applyFullscreen(activity);
  }

  /**
   * 按当前开关状态重设系统栏。
   * 供 setFullscreen 调用，也供 MainActivity#onWindowFocusChanged 调用 ——
   * 部分 ROM（尤其是带手势条的）在窗口焦点变化时会把系统栏放回来，只设一次是不够的。
   */
  public static void applyFullscreen(final Activity activity) {
    if (activity == null) return;
    loadFullscreenFlag(activity);
    final boolean enabled = fullscreenEnabled;
    activity.runOnUiThread(() -> {
      try {
        Window window = activity.getWindow();
        View decor = window.getDecorView();
        // 优先用 androidx 的 WindowInsetsController：Android 11+ 上只有它能真正把系统栏藏住，
        // 老的 SYSTEM_UI_FLAG 在很多 ROM 上已经被忽略（用户反馈「勾了状态栏还在」）。
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, decor);
        if (enabled) {
          if (controller != null) {
            controller.hide(WindowInsetsCompat.Type.systemBars());
            controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
          }
          window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        } else {
          if (controller != null) controller.show(WindowInsetsCompat.Type.systemBars());
          window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }
      } catch (Throwable ignored) {
      }
    });
  }

  @ReactMethod
  public void setFullscreen(final boolean enabled) {
    fullscreenEnabled = enabled;
    fullscreenLoaded = true;
    try {
      Activity activity = reactContext.getCurrentActivity();
      if (activity != null) {
        activity.getSharedPreferences(SP_NAME, Context.MODE_PRIVATE).edit()
          .putBoolean(SP_FULLSCREEN, enabled).apply();
      }
    } catch (Throwable ignored) {
    }
    applyFullscreen(reactContext.getCurrentActivity());
  }

  /**
   * 屏幕圆角半径（dp）。
   *
   * 有的表盘四角非常圆（R 能到短边的 1/4），界面靠边的内容会被圆角切掉：
   * 「Search for something…」的左半个字、侧边栏最上和最下的图标文字都会缺一块。
   * Android 12（API 31）起可以精确读到圆角半径，这里同步返回，JS 侧在算布局时直接用。
   * 读不到（旧系统 / 部分 ROM）返回 0，交给 JS 按屏幕短边估算。
   */
  @ReactMethod(isBlockingSynchronousMethod = true)
  public double getDisplayCornerRadius() {
    try {
      Activity activity = reactContext.getCurrentActivity();
      android.view.Display display;
      if (activity != null) {
        display = activity.getWindowManager().getDefaultDisplay();
      } else {
        WindowManager wm = (WindowManager) reactContext.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return 0;
        display = wm.getDefaultDisplay();
      }
      if (display == null) return 0;
      double px = 0;
      // 用反射调用：Display#getRoundedCorner 是 API 31 才有的，直接引用在低 compileSdk 下编不过
      try {
        java.lang.reflect.Method getCorner = android.view.Display.class.getMethod("getRoundedCorner", int.class);
        for (int i = 0; i <= 3; i++) {
          try {
            Object corner = getCorner.invoke(display, i);
            if (corner == null) continue;
            Object radius = corner.getClass().getMethod("getRadius").invoke(corner);
            if (radius instanceof Number) px = Math.max(px, ((Number) radius).doubleValue());
          } catch (Throwable ignored) {
          }
        }
      } catch (Throwable ignored) {
      }
      float density = reactContext.getResources().getDisplayMetrics().density;
      if (density <= 0) density = 1;
      return px / density;
    } catch (Throwable e) {
      return 0;
    }
  }

  @ReactMethod
  public void exitApp() {
    // https://github.com/wumke/react-native-exit-app/blob/master/android/src/main/java/com/github/wumke/RNExitApp/RNExitAppModule.java
    // android.os.Process.killProcess(android.os.Process.myPid());

    // https://stackoverflow.com/questions/6330200/how-to-quit-android-application-programmatically
    Activity currentActivity = reactContext.getCurrentActivity();
    Log.d("Utils", "Exit app...");
    if (currentActivity == null) {
      Log.d("Utils", "killProcess");
      android.os.Process.killProcess(android.os.Process.myPid());
    } else {
      currentActivity.finishAndRemoveTask();
      System.exit(0);
    }
  }

  /**
   * 重启应用。
   *
   * 之前是「先 startActivity 再立即 killProcess」，新进程还没起来就被打死，
   * 表现为重启后闪退一次。现在改成：
   * 先用 AlarmManager 预约 0.8 秒后拉起，再结束界面并杀进程 ——
   * 预约时间到达时旧进程已经没了，启动的是干净的新进程。
   */
  @ReactMethod
  public void restartApp() {
    try {
      Context context = reactContext.getApplicationContext();
      Intent intent = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
      if (intent == null) return;
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
      PendingIntent pending = PendingIntent.getActivity(
          context, 0, intent,
          PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
      AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
      if (alarm != null) {
        alarm.set(AlarmManager.RTC, System.currentTimeMillis() + 800, pending);
      }
      Activity activity = reactContext.getCurrentActivity();
      if (activity != null) activity.finishAndRemoveTask();
      new Handler(Looper.getMainLooper()).postDelayed(() -> {
        android.os.Process.killProcess(android.os.Process.myPid());
      }, 300);
    } catch (Exception e) {
      Log.e("Utils", "restartApp failed", e);
    }
  }

  @ReactMethod
  public void getSupportedAbis(Promise promise) {
    // https://github.com/react-native-device-info/react-native-device-info/blob/ff8f672cb08fa39a887567d6e23e2f08778e8340/android/src/main/java/com/learnium/RNDeviceInfo/RNDeviceModule.java#L877
    WritableArray array = new WritableNativeArray();
    for (String abi : Build.SUPPORTED_ABIS) {
      array.pushString(abi);
    }
    promise.resolve(array);
  }

  @ReactMethod
  public void installApk(String filePath, String fileProviderAuthority, Promise promise) {
    // https://github.com/mikehardy/react-native-update-apk/blob/master/android/src/main/java/net/mikehardy/rnupdateapk/RNUpdateAPK.java
    File file = new File(filePath);
    if (!file.exists()) {
      Log.e("Utils", "installApk: file doe snot exist '" + filePath + "'");
      // FIXME this should take a promise and fail it
      promise.reject("Utils", "installApk: file doe snot exist '" + filePath + "'");
      return;
    }

    if (Build.VERSION.SDK_INT >= 24) {
      // API24 and up has a package installer that can handle FileProvider content:// URIs
      Uri contentUri;
      try {
        contentUri = FileProvider.getUriForFile(getReactApplicationContext(), fileProviderAuthority, file);
      } catch (Exception e) {
        // FIXME should be a Promise.reject really
        Log.e("Utils", "installApk exception with authority name '" + fileProviderAuthority + "'", e);
        promise.reject("Utils", "installApk exception with authority name '" + fileProviderAuthority + "'");
        return;
        // throw e;
      }
      Intent installApp = new Intent(Intent.ACTION_INSTALL_PACKAGE);
      installApp.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      installApp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      installApp.setData(contentUri);
      installApp.putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, reactContext.getApplicationInfo().packageName);
      reactContext.startActivity(installApp);
      promise.resolve(null);
    } else {
      // Old APIs do not handle content:// URIs, so use an old file:// style
      String cmd = "chmod 777 " + file;
      try {
        Runtime.getRuntime().exec(cmd);
      } catch (Exception e) {
        // e.printStackTrace();
        Log.e("Utils", "installApk exception : " + e.getMessage(), e);
        promise.reject("Utils", e.getMessage());
      }
      Intent intent = new Intent(Intent.ACTION_VIEW);
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      intent.setDataAndType(Uri.parse("file://" + file), "application/vnd.android.package-archive");
      reactContext.startActivity(intent);
      promise.resolve(null);
    }
  }

  @ReactMethod
  public void screenkeepAwake() {
    // https://github.com/corbt/react-native-keep-awake/blob/master/android/src/main/java/com/corbt/keepawake/KCKeepAwake.java
    final Activity activity = getCurrentActivity();

    if (activity != null) {
      activity.runOnUiThread(() -> {
        activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
      });
    }
  }

  @ReactMethod
  public void screenUnkeepAwake() {
    // https://github.com/corbt/react-native-keep-awake/blob/master/android/src/main/java/com/corbt/keepawake/KCKeepAwake.java
    final Activity activity = getCurrentActivity();

    if (activity != null) {
      activity.runOnUiThread(() -> {
        activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
      });
    }
  }

  /**
   Gets the device's WiFi interface IP address
   @return device's WiFi IP if connected to WiFi, else '0.0.0.0'
   */
  @ReactMethod
  public void getWIFIIPV4Address(final Promise promise) throws Exception {
    // https://github.com/pusherman/react-native-network-info/blob/master/android/src/main/java/com/pusherman/networkinfo/RNNetworkInfo.java
    WifiManager wifi = (WifiManager) reactContext.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
    new Thread(new Runnable() {
      public void run() {
        try {
          WifiInfo info = wifi.getConnectionInfo();
          int ipAddress = info.getIpAddress();
          @SuppressLint("DefaultLocale") String stringip = String.format("%d.%d.%d.%d", (ipAddress & 0xff), (ipAddress >> 8 & 0xff),
            (ipAddress >> 16 & 0xff), (ipAddress >> 24 & 0xff));
          promise.resolve(stringip);
        }catch (Exception e) {
          promise.resolve(null);
        }
      }
    }).start();
  }

  // https://stackoverflow.com/a/26117646
  @ReactMethod
  public void getDeviceName(final Promise promise) {
    String manufacturer = Build.MANUFACTURER;
    String model = Build.MODEL;
    if (model.startsWith(manufacturer)) {
      promise.resolve(capitalize(model));
    } else {
      promise.resolve(capitalize(manufacturer) + " " + model);
    }
  }
  private String capitalize(String s) {
    if (s == null || s.isEmpty()) {
      return "";
    }
    char first = s.charAt(0);
    if (Character.isUpperCase(first)) {
      return s;
    } else {
      return Character.toUpperCase(first) + s.substring(1);
    }
  }

  @ReactMethod
  public void isNotificationsEnabled(final Promise promise) {
    new Thread(() -> {
      boolean enabled = NotificationPermissionUtil.isNotificationsEnabled(
        reactContext.getApplicationContext());
      promise.resolve(enabled);
    }).start();
  }

  @ReactMethod
  public void openNotificationPermissionActivity(Promise promise) {
    new Thread(() -> {
      boolean result = NotificationPermissionUtil.openNotificationPermissionActivity(
        reactContext.getApplicationContext());
      promise.resolve(result);
    }).start();
  }

  @ReactMethod
  public void shareText(String shareTitle, String title, String text) {
    Intent shareIntent = new Intent(Intent.ACTION_SEND);
    shareIntent.setType("text/plain");
    shareIntent.putExtra(Intent.EXTRA_TEXT,text);
    shareIntent.putExtra(Intent.EXTRA_SUBJECT, title);
    Objects.requireNonNull(reactContext.getCurrentActivity()).startActivity(Intent.createChooser(shareIntent, shareTitle));
  }

  // https://stackoverflow.com/questions/73463341/in-per-app-language-how-to-get-app-locale-in-api-33-if-system-locale-is-diffe
  @ReactMethod
  public void getSystemLocales(Promise promise) {
    Locale locale = null;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      LocaleListCompat list = LocaleManagerCompat.getSystemLocales(reactContext);
      if (!list.isEmpty()) {
        locale = list.get(0);
      } else {
        promise.resolve(null);
        return;
      }
    } else {
      locale = Locale.getDefault();
    }
    if (locale == null) {
      promise.resolve("");
      return;
    }

    // 格式化成 zh_cn、en_us 等
    String language = locale.getLanguage(); // zh, en
    String country = locale.getCountry();   // CN, US
    String localeStr;

    if (!country.isEmpty()) {
      localeStr = language.toLowerCase() + "_" + country.toLowerCase();
    } else {
      localeStr = language.toLowerCase();
    }

    promise.resolve(localeStr);
  }

  // https://github.com/Anthonyzou/react-native-full-screen/blob/master/android/src/main/java/com/rn/full/screen/FullScreen.java
  //  @ReactMethod
  //  public void onFullScreen() {
  //    UiThreadUtil.runOnUiThread(() -> {
  //      Activity currentActivity = reactContext.getCurrentActivity();
  //      if (currentActivity == null) return;
  //      currentActivity.getWindow().getDecorView().setSystemUiVisibility(
  //        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
  //          | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
  //          | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
  //          | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION // hide nav bar
  //          | View.SYSTEM_UI_FLAG_FULLSCREEN // hide status bar
  //          | View.SYSTEM_UI_FLAG_IMMERSIVE
  //      );
  //    });
  //  }
  //  @ReactMethod
  //  public void offFullScreen() {
  //    UiThreadUtil.runOnUiThread(() -> {
  //      Activity currentActivity = reactContext.getCurrentActivity();
  //      if (currentActivity == null) return;
  //      currentActivity.getWindow().getDecorView().setSystemUiVisibility(
  //        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
  //          | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
  //          | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
  //      );
  //    });
  //  }

  @ReactMethod
  public void getWindowSize(Promise promise) {
    WritableMap params = Arguments.createMap();

    Activity currentActivity = reactContext.getCurrentActivity();
    if (currentActivity == null) {
      params.putInt("width", 0);
      params.putInt("height", 0);
      promise.resolve(params);
      return;
    }
    // 获取当前应用可用区域大小
    Window window = currentActivity.getWindow();
    Rect rect = new Rect();
    window.getDecorView().getWindowVisibleDisplayFrame(rect);
    // View decorView = window.getDecorView();
    // int width = decorView.getMeasuredWidth();
    // int height = decorView.getMeasuredHeight();
    params.putInt("width", rect.width());
    params.putInt("height", rect.height());
    promise.resolve(params);
  }

  @ReactMethod
  public void isIgnoringBatteryOptimization(Promise promise) {
    new Thread(() -> {
      boolean result = BatteryOptimizationUtil.isIgnoringBatteryOptimization(
        reactContext.getApplicationContext(),
        reactContext.getPackageName()
      );
      promise.resolve(result);
    }).start();
  }

  @ReactMethod
  public void requestIgnoreBatteryOptimization(Promise promise) {
    new Thread(() -> {
      try {
        boolean result = BatteryOptimizationUtil.requestIgnoreBatteryOptimization(
          reactContext.getApplicationContext(),
          reactContext.getPackageName()
        );
        promise.resolve(result);
      } catch (Exception e) {
        promise.reject("ERROR", e);
      }
    }).start();
  }
}

