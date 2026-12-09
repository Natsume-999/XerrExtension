# XerrExtension · Chemdah 对话主题

XerrExtension 1.1.19 起内置 Xession 的对话方案，直接由 Xerr BossBar HUD 绘制，不再需要 Xession 插件。

## 启用方式

1. 确认服务器同时装有 **Xerr 2.3.0** 与 **Chemdah 1.1.33 / 1.1.34**。
2. 启动后日志应出现：`Chemdah 对话主题已启用 · dialog`。
3. 在 Chemdah 的对话文件里把主题改成 `dialog`：

```yaml
__option__:
  theme: 'dialog'
  title: '{name}'
```

只想让某一段对话使用该主题时，在该对话节点上单独写 `theme: 'dialog'`，其余对话保持 Chemdah 原版样式。

## 基础配置

配置文件：`plugins/XerrExtension/chemdah.yml`

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `enabled` | `true` | 关闭后不注册主题，Chemdah 对话沿用原样式 |
| `theme-name` | `dialog` | 对话文件里使用的主题名，可自行改名 |
| `hud-id` | `dialog` | HUD 标识，同一玩家多套 HUD 时用于区分 |
| `close-distance` | `1.0` | 玩家离 NPC 超过该距离自动关闭对话 |
| `animation` | `true` | 是否逐字显示 |
| `animation-ticks-per-character` | `1` | 每字间隔 tick，越大越慢 |
| `max-visible-replies` | `4` | HUD 一次显示几个选项（1–8） |
| `scroll` | `true` | 滚轮切换选项 |
| `reply-inputs` | `[left_click, right_click, swap]` | 对话中用于确认/跳过的操作 |

## 文本与配色（`format` 段）

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `title-enabled` | `true` | 是否显示标题行 |
| `title-template` | `[{title}]` | 标题模板，`{title}` 为对话标题 |
| `title-empty` | `对话` | 标题为空时的替代文本 |
| `title-color` | `dark_gray` | 标题颜色 |
| `body-template` | `{text}` | 正文每行模板，可加前缀如 `"  {text}"` |
| `body-color` | `white` | 正文颜色 |
| `blank-line-after-title` | `false` | 标题后插入空行 |
| `blank-line-before-replies` | `false` | 选项前插入空行 |
| `reply-template` | `• {index}. {reply}` | 未选中选项模板 |
| `reply-template-selected` | `▶ {index}. {reply}` | 选中选项模板 |
| `index-start` | `1` | 编号起始值；去掉模板里的 `{index}` 即不显示编号 |
| `reply-color` | `gray` | 未选中选项颜色 |
| `reply-color-selected` | `yellow` | 选中选项颜色 |
| `page-hint` | `滚轮查看更多` | 选项超出一页时的提示 |
| `page-hint-color` | `dark_gray` | 提示颜色 |
| `talking-hint` | `…` | NPC 逐字输出中的占位 |
| `talking-hint-color` | `dark_gray` | 占位颜色 |

颜色只接受原版 16 色名：`black`、`dark_blue`、`dark_green`、`dark_aqua`、`dark_red`、`dark_purple`、`gold`、`gray`、`dark_gray`、`blue`、`green`、`aqua`、`red`、`light_purple`、`yellow`、`white`。填错会回退到默认色。

修改后执行 `/xext reload` 即可重建对话实例，不需要重启服务器。

## 与四格快捷栏的关系

- 快捷栏原本锁定 5～9 格。对话开始时滚轮输入先交给对话切换选项，**不再**触发选槽纠正包。
- 对话结束后滚轮恢复原有行为：仍只能在 1～4 格间切换手持。
- 选项编号按当前页从 `index-start` 开始；回复多于 `max-visible-replies` 时滚轮翻页。

## 排查

- 日志出现 `Chemdah 对话主题无法初始化 · …`：Chemdah 版本缺少主题接口，或 Xerr 版本低于 2.3.0。
- 对话没有任何显示：确认该对话节点写了 `theme: 'dialog'`，且 `chemdah.yml` 的 `enabled` 为 `true`。
- 只显示文字、没有选项：`PlayerReply` 检查未通过，或该对话本身没有可回复项。

## 验证范围

已在独立 Leaf 1.21.11 + Chemdah 1.1.33 + Xerr 2.3.0 上验证插件加载、`dialog` 主题注册与 `/xext reload`。**真实客户端中的对话画面、逐字动画、滚轮选项与点击确认尚未实机验证**，首次上线建议先用测试账号走一遍。