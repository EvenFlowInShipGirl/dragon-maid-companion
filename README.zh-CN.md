# 龙女同伴

[English](README.md) · [CurseForge 下载](https://www.curseforge.com/minecraft/mc-mods/iaf-dragon-maid-companion)

龙女同伴是「冰与火之歌」的扩展模组。驯养的火龙、冰龙和电龙可以通过学习化为人形，陪你一起旅行。切换形态会保留伙伴的身份、年龄、装备和成长进度。

## 玩法

- 教伙伴读书学习，解锁更多装备栏，给它穿戴龙铠、武器和饰品。
- 用伙伴的行囊运送物资，让它帮忙拾取附近的掉落物。
- 骑乘人形伙伴在地面移动，成长到一定阶段后还可以载人飞行。
- 让伙伴护卫、协战，见识三种龙各自的战斗招式。
- 为每位伙伴分别设置主动攻击、仅反击和禁止攻击的生物名单。
- 用龙相镜自由搭配五官、服饰和翅膀。换装作品中收录了 **彌亞** 和 **发光的三极管** 的投稿。
- 陪伴和喂食能增进好感。好感满时，伙伴会在危急关头分出自己的生命救你。
- 在创建世界时选一位起始伙伴，也可以在冒险中找到并养育自己的龙。
- 游戏内的《龙女仆手册》介绍喂养、化形、装备和骑乘。

## 安装

使用 **Minecraft 1.20.1、Forge 和 Java 17**。客户端及联机服务端都需要安装本模组和前置。开发环境使用 Forge 47.4.10，前置版本见[英文说明](README.md#install)。可玩的发行包及更新日志发布在 [CurseForge](https://www.curseforge.com/minecraft/mc-mods/iaf-dragon-maid-companion)。

## 从源码构建

使用 JDK 17。第一次构建时，Gradle Wrapper 会按工程声明下载前置依赖。

```powershell
.\gradlew.bat build '-PreleaseWithRecall=true'
```

macOS 或 Linux 可以运行 `sh ./gradlew build -PreleaseWithRecall=true`。生成的 JAR 位于 `build/release-with-recall/libs/`。用 `sh ./gradlew runClient` 或 `.\gradlew.bat runClient` 可启动开发客户端。

Forge 构建时会自动编入 [common](common/) 的共用规则。在仓库根目录运行 `.\gradlew.bat -p common check` 或 `sh ./gradlew -p common check` 即可单独验证这些规则，无需启动游戏。

## 反馈问题

提交 GitHub Issue 时，请附上龙女同伴、Forge 和冰与火的版本，以及复现步骤。能提供相关日志或崩溃堆栈更好，发布前请去掉个人信息。

## 使用许可与署名

原创代码采用 **PolyForm Noncommercial 1.0.0**，原创模型、贴图与动画采用 **CC BY-NC 4.0**。可以按对应许可作非商业使用、修改和分享。

重新分发代码时，请保留 [NOTICE](NOTICE) 和相应许可。公开分享素材或改版时，请注明 **EvenFlowInShipGirl / 龙女同伴（Dragon Maid Companion）**，附上项目与许可链接，并注明是否修改。第三方资源的出处和适用许可见[第三方声明](THIRD_PARTY_NOTICES.md)，完整条款见[许可文件](LICENSE.md)。
