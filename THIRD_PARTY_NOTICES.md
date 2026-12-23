# 第三方开源声明与致谢

本仓库中作者原创的源码、界面与文档采用 [`MITNC-1.0`](LICENSE) 协议；下列第三方组件与素材**保持其各自原始开源协议与版权声明不变**，不受本项目 `MITNC-1.0` 重新授权影响。

---

## 1. QNX Screen 叠加层守护进程（`assets/g733_dash_dim_dpy2.bin`）

- **上游项目**：[`mmwtl/AtlasDim`](https://github.com/mmwtl/AtlasDim)（原作者 Vitaliy Mamontov）
- **原始协议**：MIT License（完整保留，未经变更）
- **修改说明**：`assets/g733_dash_dim_dpy2.bin` 基于 `mmwtl/AtlasDim` 的 `ghudbridgelited-dim` 二进制制作，仅将其中 2 处目标显示通道比较指令（偏移 `0x4964` 与 `0x5090`）修改为 `cmp w8, #2`，使其挂接至 G733 仪表显示通道 `dpy-2`（`z=5`），避免覆盖原厂 `dpy-1` 的 `EarlyTT` 硬件安全指示灯层。

> MIT License (mmwtl/AtlasDim)
>
> Permission is hereby granted, free of charge, to any person obtaining a copy
> of this software and associated documentation files (the "Software"), to deal
> in the Software without restriction, including without limitation the rights
> to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
> copies of the Software, and to permit persons to whom the Software is
> furnished to do so, subject to the following conditions:
>
> The above copyright notice and this permission notice shall be included in all
> copies or substantial portions of the Software.
>
> THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
> IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
> FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
> AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
> LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
> OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
> SOFTWARE.

---

## 2. QNX 内部通信参数参考

本项目 Android 与 QNX 内部通信入口（`192.168.118.2:23`）的公开调试参数交叉参考自以下公开仓库：

- [`Salat39/GInputBridge`](https://github.com/Salat39/GInputBridge)
- [`mmwtl/AtlasDim`](https://github.com/mmwtl/AtlasDim)
- [`GarfiledXu/dendron`](https://github.com/GarfiledXu/dendron)

---

## 3. 银河 L6 晨曦白 3D 离线烘焙素材（`assets/l6_*.webp`）

- **素材来源**：基于开源项目 [`DomeenoH/galaxy-l6-3d`](https://github.com/DomeenoH/galaxy-l6-3d)（其 README 注明原始车型模型源自 BeamNG mod → Sketchfab）离线渲染烘焙为 28 张透明 WebP 序列图与独立车灯发光层（总计约 370 KB），以适配车机 Chromium 83 WebView 的低内存 60fps 流畅运行。
- **版权说明**：感谢原作者与建模作者的开源分享。如相关版权方或原作者对本仓库随附的离线渲染图片有异议，请提交 Issue 或联系维护者，我们将在第一时间核实并移除。
