# IMU 姿态检测与跌倒告警 API

> 适用于 EANN006 设备，需 SDK 4.10+ 版本。

## 功能概览

| 功能 | 方法 | 说明 |
|------|------|------|
| IMU 姿态输出控制 | `setImuBluetoothOutputEnabled` | 开启/关闭设备蓝牙姿态数据流 |
| PIMU 原始帧监听 | `setOnPimuFrameListener` | 接收 `$PIMU` 姿态原始帧 |
| 跌倒告警监听 | `setOnFallAlarmListener` | 接收持续倾斜和疑似跌倒告警 |

---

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
| `deviceAddress` | `String` | 发送告警的蓝牙设备 MAC 地址，如 `"AA:BB:CC:DD:EE:FF"` |
| `event` | `ESFallAlarmEvent` | 告警事件对象，包含类型、状态、倾角等完整信息 |

**注意事项**

- 回调在设备数据接收线程执行，如需更新 UI 请切换到主线程
- 告警仅通过 **蓝牙** 通道上报（`$PFALL` 报文），与 USB 连接状态无关
- **告警接收不依赖姿态输出开关**：即使未调用 `setImuBluetoothOutputEnabled(true)`，蓝牙连接建立后即可收到告警

---

## ESFallAlarmEvent 数据结构

告警事件对象，对应设备蓝牙上报的 `$PFALL` 报文。**不可变对象**，可安全跨线程传递。

### 报文格式

```
$PFALL,<eventId>,<uptimeMillis>,<type>,<state>,<tiltDegrees>,<peakG>*<checksum>
```

示例：
```
$PFALL,42,1234567890,TILT,START,35.50,1.20*4A
$PFALL,42,1234570000,TILT,CLEAR,2.30,0.98*5B
```

### 枚举类型

#### ESFallAlarmEvent.Type — 告警类型

| 枚举值 | 含义 | 触发条件 |
|--------|------|----------|
| `TILT` | 持续倾斜 | 设备偏离正常姿态超过固件内置阈值，并**持续一段时间**后触发 |
| `FALL_SUSPECTED` | 疑似跌倒 | 检测到符合跌倒特征的**加速度突变**与**姿态变化**后触发 |

#### ESFallAlarmEvent.State — 告警状态

| 枚举值 | 含义 | 说明 |
|--------|------|------|
| `START` | 告警触发 | 设备检测到姿态异常，开始一次新的告警 |
| `CLEAR` | 告警解除 | 设备姿态恢复正常，对应的告警结束 |

### 字段详解

| 方法 | 类型 | 说明 |
|------|------|------|
| `getEventId()` | `long` | **事件编号**。无符号 32 位（范围 0 ~ 4,294,967,295）。同一次告警的 `START` 和 `CLEAR` 共享同一编号，用于配对告警的触发与解除。不同告警由固件递增分配不同编号。 |
| `getUptimeMillis()` | `BigInteger` | **设备开机运行时间**（毫秒）。无符号 64 位，使用 `BigInteger` 避免 Java long 符号位溢出。可用于计算两次告警的时间间隔，但**不代表日历时间**。设备重启后归零。 |
| `getType()` | `Type` | **告警类型**。`TILT`（持续倾斜）或 `FALL_SUSPECTED`（疑似跌倒）。 |
| `getState()` | `State` | **告警状态**。`START`（告警触发）或 `CLEAR`（告警解除）。 |
| `getTiltDegrees()` | `double` | **倾斜角度**（单位：度）。范围 0° ~ 180°。0° = 完全直立，90° = 水平放倒，180° = 完全倒置。表示设备当前姿态与正常直立姿态之间的夹角。 |
| `getPeakG()` | `double` | **合加速度峰值**（单位：g，1g ≈ 9.8 m/s²）。告警判定期间记录到的最大合加速度。静止时约 1.0g；跌倒过程通常远大于 1g。可辅助判断告警的严重程度。 |

### 告警生命周期

```
设备姿态正常
     │
     ▼ （姿态异常）
     │
  START ──── eventId = N
  type  = TILT 或 FALL_SUSPECTED
  tiltDegrees = 当时倾角
  peakG = 判定期间加速度峰值
     │
     ▼ （姿态恢复）
     │
  CLEAR ──── eventId = N（同一编号）
  tiltDegrees = 恢复时倾角
  peakG = 恢复判定期间加速度峰值
     │
     ▼
设备姿态正常
```

**关键规则：**

1. 每次告警 **必定** 由一对 `START` → `CLEAR` 事件组成
2. 通过 `eventId` 匹配同一次告警的 `START` 和 `CLEAR`
3. 收到 `START` 后，可能需要等待数秒甚至更长时间才会收到对应的 `CLEAR`
4. 多次告警可能交叉出现（尤其是 `TILT` 和 `FALL_SUSPECTED` 可同时存在）

### Java 使用示例

```java
ESurvey.getInstance().setOnFallAlarmListener((deviceAddress, event) -> {
    long id       = event.getEventId();       // 42
    String type   = event.getType().name();   // "TILT" 或 "FALL_SUSPECTED"
    String state  = event.getState().name();  // "START" 或 "CLEAR"
    double tilt   = event.getTiltDegrees();   // 35.50
    double peak   = event.getPeakG();         // 1.20
    BigInteger ms = event.getUptimeMillis();  // 1234567890

    if (event.getState() == ESFallAlarmEvent.State.START) {
        Log.w("FALL", String.format(Locale.US,
            "[%s] 告警触发 #%d  类型=%s  倾角=%.1f°  峰值=%.2fg  设备=%s",
            state, id, type, tilt, peak, deviceAddress));
    } else {
        Log.i("FALL", String.format(Locale.US,
            "[%s] 告警解除 #%d  类型=%s  倾角=%.1f°  设备=%s",
            state, id, type, tilt, deviceAddress));
    }
});
```

---

## 完整接入示例

```kotlin
class MainActivity : ComponentActivity() {

    private val sdk = ESurvey.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. 注册 PIMU 姿态原始帧监听
        sdk.setOnPimuFrameListener { source, frame ->
            val from = if (source == Constant.ANTENNA_SOURCE_USB) "USB" else "蓝牙"
            Log.d("IMU", "[$from] $frame")
        }

        // 2. 注册跌倒告警监听
        sdk.setOnFallAlarmListener { address, event ->
            when (event.state) {
                ESFallAlarmEvent.State.START ->
                    Log.w("FALL", "告警触发 ${event.type} #${event.eventId} " +
                            "倾角${event.tiltDegrees}° 峰值${event.peakG}g 设备=$address")
                ESFallAlarmEvent.State.CLEAR ->
                    Log.i("FALL", "告警解除 ${event.type} #${event.eventId} 设备=$address")
            }
        }

        // 3. 连接设备后，开启 IMU 姿态输出
        //    在连接成功回调或任意时刻调用，SDK 自动选择 USB/BLE 通道
        val submitted = sdk.setImuBluetoothOutputEnabled(true)
        if (!submitted) {
            Log.e("IMU", "USB 和蓝牙均未连接，无法发送指令")
        }
    }

    override fun onDestroy() {
        // 4. 关闭输出并取消监听
        sdk.setImuBluetoothOutputEnabled(false)
        sdk.setOnPimuFrameListener(null)
        sdk.setOnFallAlarmListener(null)
        super.onDestroy()
    }
}
```

---

## 常见问题

**Q: 开启姿态输出后没收到 PIMU 数据？**

检查原始消息监听中是否有 `NRTK000,202` 应答。应答中第三个字段为 `0` 表示成功，非零为固件拒绝。

**Q: 跌倒告警监听和姿态输出开关有关联吗？**

无关联。`setOnFallAlarmListener` 接收的告警由设备固件独立判定和推送，不受 `setImuBluetoothOutputEnabled` 开关影响。蓝牙连接建立后即可接收告警。

**Q: USB 和蓝牙同时连接时，告警从哪个通道上报？**

告警仅通过 **蓝牙** 上报（`$PFALL` 报文）。PIMU 姿态帧则两路独立交付。

**Q: `getUptimeMillis()` 为什么用 `BigInteger` 而不是 `long`？**

设备上报的开机时间为无符号 64 位整数，最大值为 18,446,744,073,709,551,615（约 5.8 亿年）。Java 的 `long` 是有符号类型，当值超过 `Long.MAX_VALUE`（约 2.9 亿年）时会溢出为负数，因此使用 `BigInteger` 确保正确性。

**Q: 如何配对 START 和 CLEAR 事件？**

通过 `getEventId()` 匹配。收到 `START` 时记录 eventId，后续收到相同 eventId 的 `CLEAR` 即表示该次告警结束。
