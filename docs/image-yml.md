# 悬停贴图（image.yml）

XerrExtension 用 `plugins/XerrExtension/image.yml` 定义所有悬停贴图：位置、字体与图片来源都写在这里。

## 定义格式

```yaml
images:
  # 定义名 (不重复即可)
  item_browser:
    # x 轴
    x: 140
    # y 轴
    y: 18
    # 字体
    font: minecraft:gui
    # 读取贴图文件
    file: assets/item_browser.png
```

| 字段 | 说明 |
| --- | --- |
| 定义名 | 文本引用时使用，如 `<<item_hover:item_browser>>` |
| `x` / `y` | 贴图左上角相对 GUI 中心的偏移，单位 GUI 像素，右/下为正 |
| `font` | 目标字体，默认 `minecraft:default_extension` |
| `file` | 相对 `plugins/XerrExtension/` 的路径，可写 `assets/x.png` 或 `x.png` |

## 工作方式

1. 插件读取 `image.yml`，校验每个 `file` 是否存在。
2. 为每个定义分配一个 Unicode 私用区字形（U+E000 起）。
3. 把贴图按 `font` 分组写入资源包的 `assets/minecraft/font/<字体>.json`。
4. 文本中出现 `<<item_hover:定义名>>` 时替换为该字形，并写入 `x` / `y` 编码的颜色。

贴图位置是**屏幕固定的 GUI 坐标**，与文字排版位置无关；同一张图在一屏内只会显示在同一个位置。

## 限制

- `x` 可编码范围是 -96～95，`y` 是 -128～127；越界会被夹住并在日志中提示。
- 同一张图在同一条文本里写多次仍然重叠在同一个点。
- 文本引用覆盖聊天、ActionBar、Title、Subtitle 四条出站链路。
- 新增或删除定义后字形编号会重排，需要 `/xext reload` 重建资源包并让客户端重新下载。

## 排查

| 现象 | 检查 |
| --- | --- |
| 日志提示 `没有填写 file` | 该定义缺少 `file` |
| 日志提示 `指向不存在的贴图` | 路径写错，注意是相对插件目录 |
| 日志提示 `坐标越界` | 调整 `x` / `y` 到可编码范围 |
| 文本中的引用原样显示 | 定义名拼错，或 `text-hover.enable` 为 false |
