import { AppState, NativeEventEmitter, NativeModules } from 'react-native'

const { UtilsModule } = NativeModules

export const exitApp = UtilsModule.exitApp

/**
 * 屏幕圆角半径（dp，同步调用）。
 * 读不到时返回 0（旧系统 / 方法不存在），由调用方按屏幕尺寸估算。
 */
export const getDisplayCornerRadius = (): number => {
  try {
    const fn = UtilsModule?.getDisplayCornerRadius as undefined | (() => number)
    if (typeof fn != 'function') return 0
    const r = Number(fn())
    return Number.isFinite(r) && r > 0 ? r : 0
  } catch (err) {
    return 0
  }
}

/**
 * 申请全面屏（沉浸式）：隐藏状态栏与手势条。
 * 传 false 恢复系统栏。老版本/不支持的 ROM 上调用无效，不抛错。
 */
export const setFullscreen = (enabled: boolean): void => {
  try {
    const fn = UtilsModule?.setFullscreen as undefined | ((enabled: boolean) => void)
    if (typeof fn != 'function') return
    fn(enabled)
  } catch (err) {
    // 不支持就算了，不影响其它功能
  }
}

/**
 * 底部手势条 / 导航栏高度（dp，同步）。读不到返回 0。
 */
export const getNavigationBarInset = (): number => {
  try {
    const fn = UtilsModule?.getNavigationBarInset as undefined | (() => number)
    if (typeof fn != 'function') return 0
    const v = Number(fn())
    return Number.isFinite(v) && v > 0 ? v : 0
  } catch (err) {
    return 0
  }
}

export const getSupportedAbis = UtilsModule.getSupportedAbis
export const restartApp = UtilsModule.restartApp

export const installApk = (filePath: string, fileProviderAuthority: string) => UtilsModule.installApk(filePath, fileProviderAuthority)


export const screenkeepAwake = () => {
  if (global.lx.isScreenKeepAwake) return
  global.lx.isScreenKeepAwake = true
  UtilsModule.screenkeepAwake()
}
export const screenUnkeepAwake = () => {
  // console.log('screenUnkeepAwake')
  if (!global.lx.isScreenKeepAwake) return
  global.lx.isScreenKeepAwake = false
  UtilsModule.screenUnkeepAwake()
}

export const getWIFIIPV4Address = UtilsModule.getWIFIIPV4Address as () => Promise<string>

export const getDeviceName = async(): Promise<string> => {
  return UtilsModule.getDeviceName().then((deviceName: string) => deviceName || 'Unknown')
}

export const isNotificationsEnabled = UtilsModule.isNotificationsEnabled as () => Promise<boolean>

export const requestNotificationPermission = async() => new Promise<boolean>((resolve) => {
  let subscription = AppState.addEventListener('change', (state) => {
    if (state != 'active') return
    subscription.remove()
    setTimeout(() => {
      void isNotificationsEnabled().then(resolve)
    }, 1000)
  })
  UtilsModule.openNotificationPermissionActivity().then((result: boolean) => {
    if (result) return
    subscription.remove()
    resolve(false)
  })
})

export const shareText = async(shareTitle: string, title: string, text: string): Promise<void> => {
  UtilsModule.shareText(shareTitle, title, text)
}

export const getSystemLocales = async(): Promise<string> => {
  return UtilsModule.getSystemLocales()
}

export const onScreenStateChange = (handler: (state: 'ON' | 'OFF') => void): () => void => {
  // eslint-disable-next-line @typescript-eslint/no-unsafe-argument
  const eventEmitter = new NativeEventEmitter(UtilsModule)
  const eventListener = eventEmitter.addListener('screen-state', event => {
    handler(event.state as 'ON' | 'OFF')
  })

  return () => {
    eventListener.remove()
  }
}

export const getWindowSize = async(): Promise<{ width: number, height: number }> => {
  return UtilsModule.getWindowSize()
}

export const onWindowSizeChange = (handler: (size: { width: number, height: number }) => void): () => void => {
  UtilsModule.listenWindowSizeChanged()
  // eslint-disable-next-line @typescript-eslint/no-unsafe-argument
  const eventEmitter = new NativeEventEmitter(UtilsModule)
  const eventListener = eventEmitter.addListener('screen-size-changed', event => {
    handler(event as { width: number, height: number })
  })

  return () => {
    eventListener.remove()
  }
}

export const isIgnoringBatteryOptimization = async(): Promise<boolean> => {
  return UtilsModule.isIgnoringBatteryOptimization()
}

export const requestIgnoreBatteryOptimization = async() => new Promise<boolean>((resolve) => {
  let subscription = AppState.addEventListener('change', (state) => {
    if (state != 'active') return
    subscription.remove()
    setTimeout(() => {
      void isIgnoringBatteryOptimization().then(resolve)
    }, 1000)
  })
  UtilsModule.requestIgnoreBatteryOptimization().then((result: boolean) => {
    if (result) return
    subscription.remove()
    resolve(false)
  })
})
