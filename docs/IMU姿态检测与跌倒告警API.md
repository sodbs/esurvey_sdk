# IMU 姿态检测与跌倒告警 API

> 适用于 EANN006 设备，需 SDK 4.10+ 版本。

## 功能概览

| 功能 | 方法 | 说明 |
|------|------|------|
| IMU 姿态输出控制 | `setImuBluetoothOutputEnabled` | 开启/关闭设备蓝牙姿态数据流 |
| PIMU 原始帧监听 | `setOnPimuFrameListener` | 接收 `$PIMU` 姿态原始帧 |
| 跌倒告警监听 | `setOnFallAlarmListener` | 接收持续倾斜和疑似跌倒告警 |

## 接口详解

### 1. setImuBluetoothOutputEnabled

控制 EANN006 的 IMU 蓝牙姿态数据输出。SDK 自动选择通道：**USB 串口优先**，USB 未连接时走蓝牙 BLE。

```java
boolean success = ESurvey.getInstance().setImuBluetoothOutputEnabled(true);  // 开启
boolean success = ESurvey.getInstance().setImuBluetoothOutputEnabled(false); // 关闭
```

**参数**

| 参数 | 类型 | 说明 |
|------|------|------|
| `enabled` | `boolean` | `true` 开启姿态输出，`false` 关闭 |

**返回值**

| 类型 | 说明 |
|------|------|
| `boolean` | `true` — 指令已成功提交（串口写入成功或 BLE 请求已接受）；`false` — USB 和蓝牙均未连接 |

**通道选择逻辑**

```
USB 已连接？ ──是──▶ 通过 USB 串口发送 NRTK202 指令
     │
     否
     │
     ▼
BLE 已连接？ ──是──▶ 通过 BLE 发送 NRTK202 指令（自动等待通知订阅就绪）
     │
     否
     │
     ▼
  返回 false
```

**注意事项**

- 指令发送为异步操作，固件执行结果通过原始消息监听中的 `NRTK000,202` 应答确认
- 通过 BLE 发送时，若蓝牙通知订阅尚未就绪，SDK 会暂存请求并在就绪后自动发送
- 开启姿态输出后，可通过 `setOnPimuFrameListener` 接收 `$PIMU` 数据帧

---

### 2. setOnPimuFrameListener

监听 USB 和蓝牙收到的、**校验通过**的 PIMU 姿态原始帧。

```java
ESurvey.getInstance().setOnPimuFrameListener(new ESPimuFrameListener() {
    @Override
    public void onPimuFrame(int source, String frame) {
        // source: Constant.ANTENNA_SOURCE_USB 或 Constant.ANTENNA_SOURCE_BLUETOOTH
        // frame: "$PIMU,12,3456,1.25,-2.50,30.00,C*44" 格式的原始文本
    }
});

// 取消监听
ESurvey.getInstance().setOnPimuFrameListener(null);
```

**回调参数**

| 参数 | 类型 | 说明 |
|------|------|------|
| `source` | `int` | 数据来源：`Constant.ANTENNA_SOURCE_USB` 或 `Constant.ANTENNA_SOURCE_BLUETOOTH` |
| `frame` | `String` | 从 `$PIMU` 到校验码的原始文本，末尾不含 CR/LF |

**注意事项**

- 回调在设备数据接收线程执行，如需更新 UI 请切换到主线程
- 两路（USB + 蓝牙）同时连接时，各自独立交付收到的帧
- 仅交付校验通过的帧，校验失败的帧会被静默丢弃

---

### 3. setOnFallAlarmListener

监听 EANN006 蓝牙上报的**持续倾斜**和**疑似跌倒**告警。

```java
ESurvey.getInstance().setOnFallAlarmListener(new ESFallAlarmListener() {
    @Override
    public void onFallAlarm(String deviceAddress, ESFallAlarmEvent event) {
        // deviceAddress: 蓝牙设备 MAC 地址
        // event: 告警事件详情
    }
});

// 取消监听
ESurvey.getInstance().setOnFallAlarmListener(null);
```

**回调参数**

| 参数 | 类型 | 说明 |
|------|------|------|
| `deviceAddress` | `String` | 发送告警的蓝牙设备 MAC 地址 |
| `event` | `ESFallAlarmEvent` | 告警事件对象 |

---

### ESFallAlarmEvent 数据结构

```java
public final class ESFallAlarmEvent {
    public enum Type { TILT, FALL_SUSPECTED }
    public enum State { START, CLEAR }
}
```

**字段说明**

| 方法 | 类型 | 说明 |
|------|------|------|
| `getEventId()` | `long` | 无符号 32 位事件编号，同一次告警的 `START` 和 `CLEAR` 使用同一编号 |
| `getUptimeMillis()` | `BigInteger` | 告警发生时设备的开机毫秒数（无符号 64 位） |
| `getType()` | `Type` | `TILT` — 持续倾斜；`FALL_SUSPECTED` — 疑似跌倒 |
| `getState()` | `State` | `START` — 告警触发；`CLEAR` — 姿态恢复/告警解除 |
| `getTiltDegrees()` | `double` | 告警发生时的倾角（单位：度） |
| `getPeakG()` | `double` | 告警判定期间的合加速度峰值（单位：g） |

**告警类型**

| Type | 含义 | 触发条件 |
|------|------|----------|
| `TILT` | 持续倾斜 | 设备持续偏离正常姿态超过阈值 |
| `FALL_SUSPECTED` | 疑似跌倒 | 检测到疑似跌倒的加速度和姿态变化 |

**告警生命周期**

```
设备姿态异常 ──▶ START (eventId=N) ──▶ 姿态恢复 ──▶ CLEAR (eventId=N)
```

每次告警由一对 `START` / `CLEAR` 事件组成，通过 `eventId` 关联。

---

## 完整接入示例

```kotlin
val sdk = ESurvey.getInstance()

// 1. 注册监听器（建议在 Activity.onCreate 中执行）
sdk.setOnPimuFrameListener { source, frame ->
    val from = if (source == Constant.ANTENNA_SOURCE_USB) "USB" else "蓝牙"
    Log.d("IMU", "[$from] $frame")
}

sdk.setOnFallAlarmListener { address, event ->
    when (event.state) {
        ESFallAlarmEvent.State.START ->
            Log.w("FALL", "告警触发 ${event.type} #${event.eventId} " +
                "倾角${event.tiltDegrees}° 峰值${event.peakG}g")
        ESFallAlarmEvent.State.CLEAR ->
            Log.i("FALL", "告警解除 ${event.type} #${event.eventId}")
    }
}

// 2. 连接设备后，开启 IMU 姿态输出
// （在连接成功回调或任意时刻调用，SDK 自动选择 USB/BLE 通道）
val submitted = sdk.setImuBluetoothOutputEnabled(true)
if (!submitted) {
    Log.e("IMU", "USB 和蓝牙均未连接")
}

// 3. 不再需要时关闭
sdk.setImuBluetoothOutputEnabled(false)

// 4. 页面销毁时取消监听
override fun onDestroy() {
    sdk.setOnPimuFrameListener(null)
    sdk.setOnFallAlarmListener(null)
    super.onDestroy()
}
```

## 常见问题

**Q: 开启姿态输出后没收到 PIMU 数据？**

检查原始消息监听中是否有 `NRTK000,202` 应答。应答中第三个字段为 `0` 表示成功，非零为固件拒绝。

**Q: 跌倒告警监听和姿态输出开关有关联吗？**

无关联。`setOnFallAlarmListener` 接收的告警由设备固件独立判定和推送，不受 `setImuBluetoothOutputEnabled` 开关影响。蓝牙连接建立后即可接收告警。

**Q: USB 和蓝牙同时连接时，告警从哪个通道上报？**

告警仅通过**蓝牙**上报（`$PFALL` 帧）。PIMU 姿态帧则两路独立交付。
