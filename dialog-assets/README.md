# 对话贴图与位置

对话走 Xerr 的 BossBar HUD，所以**贴图和位置都不在 XerrExtension 里**，改 Xerr 的配置：

| 想改什么 | 改哪里 |
| --- | --- |
| 对话文字/条的上下位置、与其它信息的间距 | `plugins/Xerr/core/display/external-bossbars.yml` |
| BossBar 条底图与进度条贴图 | `plugins/Xerr/core/assets/image/xerr_ui/bossbar/textures/*.png` + 同目录 `config.yml` |
| 文字字体、字号 | 同上文件里的 `title.font`，字体定义在 `plugins/Xerr/core/assets/font/` |

## 本目录内容

- `bossbar/textures/dialog_background.png`、`dialog_progress.png`：一套暗色金边的 BossBar 皮肤（182×5）
- `bossbar/config-snippet.yml`：贴图声明，合并进 `.../image/xerr_ui/bossbar/config.yml` 的 `img` 段
- `external-bossbars.snippet.yml`：位置与偏移示例
- `build_skin.py`：重新生成贴图的脚本，改颜色后可直接重跑

## 安装步骤

1. 把 `bossbar/textures/` 下两张 PNG 复制到
   `plugins/Xerr/core/assets/image/xerr_ui/bossbar/textures/`
2. 把 `bossbar/config-snippet.yml` 里的 `img` 两项合并进同目录 `config.yml`（不要整份覆盖）。
3. 在 `plugins/Xerr/core/display/external-bossbars.yml` 里按需调整 `position`、`gap-y`、`title.y`、`bar.y`。
4. 执行 `/xerr reload`，客户端重新下载资源包后生效。

## 关于「对话框底板」

Xerr 的底板图（`xerr_ui:panel:dialog`，即 `panel/textures/dialog.png`）属于 Stack/HUD 布局体系，位置写在
`plugins/Xerr/core/layout/*.yml` 的 `anchor`、`x`、`y`、`image` 里。

它和对话文字**不是同一层**：对话文字是 BossBar 标题，底板是 Stack 画布元素。直接加一个底板布局，会得到一块空面板，而不是「文字落在面板里」。要让文字真正嵌进底板，需要把 Xerr 的 Stack 渲染顺序和文字锚点一起对齐，这属于后续改造项，本次没有生成不可用的布局文件。

## 回滚

- 贴图：删掉新增的两张 PNG 和 `config.yml` 里对应的两个 `img` 条目。
- 位置：恢复 `external-bossbars.yml` 原来的值。

修改后如果条变形，优先检查 `height`（当前 5）是否与 PNG 实际高度一致。