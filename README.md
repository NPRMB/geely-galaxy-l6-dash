# 银河 L6 仪表与能量中心（Galaxy L6 Dash）

**简体中文** | [English](README.en.md) | [第三方声明](THIRD_PARTY_NOTICES.md)

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-red.svg)](LICENSE)

> **本项目由 Gemini4neon 与 DeepSeek V4.1 协助开发与编译**
>
> 适用于 **2024 款吉利银河 L6（125km 1.5T 3DHT，SA8155P G733 平台，Flyme Auto `2026.24.1`，Android 11 / SDK 30）** 的 **100% 离线只读（Read-Only）** 自定义全液晶真仪表（Digital Instrument Cluster）与能量中心。
>
> 配套开源信号手册（2,108 项实车校准 VHAL / AdaptAPI 信号）：[**NPRMB/geely-galaxy-l6-vhal-signals**](https://github.com/NPRMB/geely-galaxy-l6-vhal-signals)

---

## 行车安全与免责声明

1. **100% 严格只读遥测（Read-Only Telemetry）**：
   - 全程不调用任何 VHAL `set()` 或 `ICarFunction.setFunctionValue()` 写入接口。
   - `BodyControlCatalog.java` 中收录的车身舒适接口默认总闸 `CONTROL_ENABLED = false` 硬锁死，无 UI 入口、无写接口。
2. **QNX 纯内存安全边界（RAM-Only Safety Boundary）**：
   - 绝不修改、挂写或触碰原厂 `/apps` 分区，绝不终止或篡改原厂 `CMW_Cluster`、`EarlyTT`（硬件安全指示灯层）、`FUSA-ONEOS` 或 `signature-unit-controller`。
   - 投屏守护进程仅运行于纯内存 `/tmp` 目录，启动参数自带 **4 秒超时看门狗（Watchdog，`--watchdog-ms 4000`）** 与 `BYE` 自动撤窗机制：若 App 闪退或停止推流超过 4 秒，QNX 端自动撤除叠加层并瞬间恢复原厂仪表，防止画面定格假死。
   - 严守 FUSA MISR CRC 纯黑安全区（顶栏、底栏与最右侧 `(P)` 区域保持纯黑 `#000000` 避让），避免触发原车仪表安全校验告警。
3. **免责声明**：
   - 本项目仅供个人技术学习与离线研究使用，**严禁在驾驶过程中操作或分心查看**。
   - 使用、编译或安装本项目所产生的任何直接或间接风险，均由使用者自行承担。

---

## 核心特性

- **双通道只读实车数据采集（免 Root）**（完整 2,108 项属性 ID、换算公式与实车校准表见开源信号库 [**`NPRMB/geely-galaxy-l6-vhal-signals`**](https://github.com/NPRMB/geely-galaxy-l6-vhal-signals) · [全量分类目录 `CATALOG.md`](https://github.com/NPRMB/geely-galaxy-l6-vhal-signals/blob/main/CATALOG.md) · [机器可读校准表 `signals_verified.json`](https://github.com/NPRMB/geely-galaxy-l6-vhal-signals/blob/main/signals_verified.json)）：
  - **Android HIDL VHAL 直连**：读取 1.5T 发动机转速（RPM）、`3DHT` 真实物理挡位（`D1/D2/D3`）、混动能量流、综合驱动功率、油门/刹车踏板、四轮胎压胎温（TPMS）、方向盘转角、转向灯、6 颗泊车雷达、开门盲区预警（DOW）及 245 项 `CLUSTER_ADAS_*` 智驾信号。
  - **ECarX AdaptAPI 只读反射**：读取原厂校准油量百分比、纯电/燃油/综合总续航、IPK 仪表车速、整车总里程（ODO）与 4 种驾驶模式（智能 / 纯电 / 增程 / 性能）。
- **原生 `1920×532` QNX 真仪表投屏（冷启约 2.17 秒自动拉起）**：
  - 复用隐藏显示通道 `displayId=1` 托管 `ClusterPresentation` 渲染，通过 TCP `gcp/1` RLE32 实时推流至 QNX `dpy-2 (z=5)`，原厂 `dpy-1` 的 `EarlyTT` 硬件安全指示灯天然位于最上层。
- **两套独立原生真仪表主题**：
  1. **GEELY 碳纤三联混动**（`assets/ui-cluster.html`）：`x=960px` 严格对称三联表（左非线性功率表、中车速表、右 6000 转红线转速表）+ 左翼晨曦白 L6 俯视实车灯组与 3DHT 能量流 + 右翼 4 模式与双续航。
  2. **银河 L6 智驾车尾 SR（Surroundings Rendering，环境感知渲染）**（`assets/ui-cluster-l6rear.html`）：接入原厂 `CLUSTER_ADAS_*` 信号（道路曲率、左右车道线虚实与颜色、周围 11 个移动目标、ACC/ICC 设定速度与跟车时距、TSR 限速标、盲区雷达预警）+ 60fps Canvas 2D 弯曲三车道渲染。
- **中控主屏能量中心（`assets/ui-main.html`）**：
  - 车规 2× 逻辑视口，内置 17 帧晨曦白 L6 离线烘焙（Offline-Baked）3D 旋转车模（P 挡 3/4 影棚态与 D/R 挡俯视行驶态自动切换 + 实车灯组与能量流）、真仪表主题切换、VHAL 方向盘按键盲切绑定与参数设置。
- **同平台兼容性备注**：同平台 **吉利银河 L7（SA8155P / Flyme Auto）** 底层信号与架构相通（注意 L7 副驾娱乐屏占用 `displayId=1`，移植时需避让）。

---

## 当前版本（`v1.0.0`）状态与待办

当前 `v1.0.0` 已在实车完成道路行驶校准、冷启自动投屏验收与稳定运行，以下模块仍在开发中：
- [ ] **音乐信息模组**：修复 `AndroidManifest.xml` 中 `MediaMonitorService` 与 `SteeringKeyService` 的 `exported` 属性，完善 Flyme Auto 音乐包名识别。
- [ ] **导航左翼模组**：适配车机高德地图（`com.autonavi.minimap` + `ecarx.naviservice`）通知栏与实车广播读取。

---

## 安装与编译

### 直接安装（推荐）
前往 [**Releases**](https://github.com/NPRMB/geely-galaxy-l6-dash/releases) 下载实车已验证版 `g733-dash-v1.apk` 安装至车机即可。

### 本地自行编译（Windows PowerShell）
本仓库采用无 Gradle 极简脚本 [`build.ps1`](build.ps1)（需 JDK 8+）。仓库不含 Android SDK 工具与签名私钥，请自行准备并放入 `tools/` 目录：

```text
tools/
├── android-30.jar               # Android SDK Platform 30 android.jar
├── r8.jar                       # R8 / D8 编译器 jar
└── build-tools/
    ├── aapt2.exe
    ├── zipalign.exe
    └── lib/apksigner.jar
```

在项目根目录执行：

```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1
```

首次编译会自动在 `tools/g733_debug.jks` 生成本地调试签名密钥，产物输出至 `dist/g733-dash-v1.apk`。

### 电脑端无车预览调试
```bash
python dev/preview.py 8765
```
启动后浏览器访问 `http://127.0.0.1:8765` 即可加载 `dev/mock.json` 实车快照离线调试界面。

---

## 致谢

- **AI 协助开发与编译**：本项目由 **Gemini4neon** 与 **DeepSeek V4.1** 协助完成代码编写、信号校准、架构设计与编译验证。
- **开源项目参考**：
  - 感谢 [**mmwtl/AtlasDim**](https://github.com/mmwtl/AtlasDim)（MIT）提供的 QNX Screen 叠加层守护进程方案与原版 `ghudbridgelited-dim`。
  - 感谢 [**Salat39/GInputBridge**](https://github.com/Salat39/GInputBridge)、[**mmwtl/AtlasDim**](https://github.com/mmwtl/AtlasDim) 与 [**GarfiledXu/dendron**](https://github.com/GarfiledXu/dendron) 提供的公开 QNX 调试参数参考。
  - 感谢 [**DomeenoH/galaxy-l6-3d**](https://github.com/DomeenoH/galaxy-l6-3d) 提供的银河 L6 3D 展厅模型用于离线烘焙透明车模素材。
- 详细协议与声明见 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。

---

## 许可协议

- 本项目原创源码、界面与文档基于 [**MIT + NO CLAUDE License (`MITNC-1.0`)**](LICENSE)（[`the-shop/mitnc`](https://github.com/the-shop/mitnc)，`SPDX: LicenseRef-MITNC-1.0`）发布——属于**源码公开协议（Source-Available License）**：对除 **Anthropic, PBC** 及其关联实体、爬虫与训练/评估系统之外的所有个人、开发者与组织提供等同 MIT 的自由使用、修改与分发权限，并明令禁止 Anthropic 用于任何读取、爬取、训练或评估用途。
- 随附第三方组件（如基于 `mmwtl/AtlasDim` 的 `assets/g733_dash_dim_dpy2.bin`）继续遵循其各自原始协议，详见 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。
