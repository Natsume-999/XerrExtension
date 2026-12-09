# XerrExtension

Xerr 的扩展插件：为 CraftEngine 物品提供 GUI 悬停贴图、文本贴图引用，并接管原版快捷栏布局。
基于 [TabooLib](https://taboolib.com) 6.5 共享运行时开发。

## 功能

- **悬停贴图**：通过 `image.yml` 定义贴图，按 `x` / `y` / `font` 显示在指定 GUI 位置。
- **文本引用**：在聊天、ActionBar、Title、Subtitle 中写 `<<item_hover:名称>>` 即可插入贴图。
- **快捷栏覆盖**：把原版快捷栏改为自定义布局，可限定可见槽位与不可手持槽位。
- **Chemdah 对话主题**：可选，提供 `dialog` 主题，由 Xerr BossBar HUD 渲染对话与选项（见 `docs/chemdah-dialogue.md`）。

## 运行要求

| 依赖 | 版本 | 必需 |
| --- | --- | --- |
| Paper / Leaf | 1.21+ | 是 |
| Xerr | 2.3.0+ | 是 |
| CraftEngine | 26.9+ | 是 |
| packetevents | 2.14+ | 是 |
| TabooLib 运行时 | 6.5 | 由插件自动下载 |
| Chemdah | 1.1.33+ | 可选 |

插件本体不含 TabooLib 与 Kotlin 标准库，首次启动时由 TabooLib 启动器下载共享运行时并缓存到服务端。

## 配置

`config.yml`

```yaml
language: zh_CN
debug: false

resource-pack:
  compression: true
  output: "generated/resource_pack.zip"

minecraft-hotbar:
  enable: true
  align: bottom-right
  anchor: {x: -112, y: -42}
  layout:
    1: {x: 5, y: 13}
    2: {x: 31, y: 13}
    3: {x: 57, y: 13}
    4: {x: 83, y: 13}
  hand: [5, 6, 7, 8, 9]

text-hover:
  enable: true
```

`image.yml` 定义悬停贴图：

```yaml
images:
  item_browser:
    x: 140
    y: 18
    font: minecraft:gui
    file: assets/item_browser.png
```

- `file` 相对 `plugins/XerrExtension/`，可写 `assets/x.png` 或 `x.png`。
- `x` / `y` 相对 GUI 中心，单位为 GUI 像素。
- `font` 决定贴图挂在哪个字体上，默认 `minecraft:default_extension`。

## 命令

| 命令 | 说明 |
| --- | --- |
| `/xext reload` | 重载配置、贴图定义并重建资源包 |
| `/xext status` | 查看贴图数量、资源包与集成状态 |
| `/xext pack` | 强制重建资源包 |

权限：`xerrenterval.command`

## 构建

需要 JDK 21 与 Gradle 8（TabooLib 6.5 构建插件不支持 Gradle 9）：

```bash
gradle build
```

产物位于 `build/libs/XerrExtension-<版本>.jar`。

## 文档

- [悬停贴图 image.yml](docs/image-yml.md)
- [Chemdah 对话主题](docs/chemdah-dialogue.md)

## 许可

GPL-3.0，见 [LICENSE-GPL-3.0.txt](LICENSE-GPL-3.0.txt)。
