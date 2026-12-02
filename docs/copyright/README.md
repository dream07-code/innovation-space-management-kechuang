# 软件著作权登记材料

## 已生成

| 文件 | 说明 |
| --- | --- |
| `源代码文档_AI编程实训助手_V1.0.pdf` | 源程序（前 30 页 + 后 30 页，共 60 页，每页 50 行，页眉含软件名称、版本号与页码） |

## 重新生成

代码变更后（或改软件名称/版本号）执行：

```bash
python tools/copyright/gen_source_doc.py
```

脚本用 Edge 无头模式把排版好的 HTML 打印成 PDF，中间产物在 `build/copyright/`（已被 `.gitignore` 忽略）。
软件名称与版本号在 `tools/copyright/gen_source_doc.py` 顶部的 `SOFTWARE_NAME` / `SOFTWARE_VERSION` 修改，
必须与登记表一字不差。

## 收录范围

- `backend/src/main/java`、`backend/src/main/resources/mapper`、`backend/src/main/resources/db/migration`、`frontend/src`
- 仅 `.java` / `.xml` / `.sql` / `.vue` / `.ts`
- 排除：后端测试（`src/test` 本就不在范围内）、前端 `__tests__` 与 `*.spec.ts`、开发桩 `mocks/`、OpenAPI 生成的 `types.gen.ts` 与 `*.d.ts`

## 版面口径

- A4 纵版，页边距 12mm，正文 9pt 等宽字体，行高 1.5；
- 每页固定 50 个物理行，超长行按 90 列折行（中文按 2 列计），续行缩进两格，保证不溢出、不裁切；
- 页码连续编号 1–60，直接从源码头部 1500 行接尾部 1500 行。

## 仍需自行准备

- 软件著作权登记申请表（在线填报，软件全称与版本须与本文件页眉一致）；
- 软件说明书 / 用户手册：仓库内 `docs/user-manual.md` 已是完整底稿，但**界面截图缺失**（`docs/screenshots.md` 有清单），需按清单补图后排版；
- 身份证明（个人：身份证；单位：营业执照）。
