# Dragon Maid Companion

[简体中文](README.zh-CN.md) · [Downloads on CurseForge](https://www.curseforge.com/minecraft/mc-mods/iaf-dragon-maid-companion)

Dragon Maid Companion is an add-on for Ice and Fire: Dragons. Your tamed fire, ice, and lightning dragons can learn to take humanoid form and travel beside you. They keep their identity, age, equipment, and progress when they change form.

## What you can do

- Teach your dragons, unlock more equipment slots, and fit them out with armor, weapons, and accessories.
- Give companions supplies to carry and have them pick up nearby drops.
- Ride humanoid companions on the ground and take flight with older dragons.
- Have your dragons guard you, fight alongside you, and use species-specific attacks.
- Choose which mobs each companion should seek out, counter, or leave alone.
- Use the Dragon's Mirror to mix and match features, outfits, and wings. The wardrobe includes artwork by **彌亞** and **发光的三极管**.
- Build affinity by spending time together and feeding your dragon. At full affinity, a companion can share its own health to save you.
- Choose a starting companion when you create a world, or find and raise your own dragon.
- Open the in-game Dragon Maid guide for instructions on feeding, transformations, equipment, and riding.

## Install

Use **Minecraft 1.20.1**, **Forge**, and **Java 17**. Install the add-on and its dependencies on the client and on any server you play on.

| Required mod | Version used for development |
| --- | --- |
| [Ice and Fire: Dragons](https://www.curseforge.com/minecraft/mc-mods/ice-and-fire-dragons) | 2.1.13-1.20.1-beta-5 |
| [Citadel](https://www.curseforge.com/minecraft/mc-mods/citadel) | 2.5.3 for Minecraft 1.20.1 |
| [GeckoLib](https://www.curseforge.com/minecraft/mc-mods/geckolib) | 4.7.4 for Forge |
| [Patchouli](https://www.curseforge.com/minecraft/mc-mods/patchouli) | 1.20.1-85-FORGE |

Use the [CurseForge project page](https://www.curseforge.com/minecraft/mc-mods/iaf-dragon-maid-companion) for playable releases and changelogs. This repository contains the Forge 1.20.1 development source.

## Build from source

Use JDK 17. The Gradle wrapper downloads Forge and the declared mod dependencies on the first build. The development project uses Forge 47.4.10.

```sh
sh ./gradlew build -PreleaseWithRecall=true
```

```powershell
.\gradlew.bat build '-PreleaseWithRecall=true'
```

The JAR is written to `build/release-with-recall/libs/`. Use `sh ./gradlew runClient` or `.\gradlew.bat runClient` to launch the development client.

The Forge build includes the rules in [common](common/) automatically. To check those rules without starting Minecraft, run `sh ./gradlew -p common check` or `.\gradlew.bat -p common check` from the repository root.

## Report a problem

Open a GitHub issue with your Dragon Maid Companion version, Forge and Ice and Fire versions, and steps to reproduce the problem. Include the relevant part of the log or crash report when available. Remove personal information before posting.

## License and attribution

Original code is licensed under **PolyForm Noncommercial 1.0.0**. Original models, textures, and animations are licensed under **CC BY-NC 4.0**. You can use, modify, and share them for noncommercial purposes under the applicable terms.

When redistributing code, keep the [required notice](NOTICE) and the applicable license. When sharing artwork or an adaptation, credit **EvenFlowInShipGirl** and **Dragon Maid Companion**, link to the project and the license, and indicate any changes. See the [license details](LICENSE.md) and [third-party notices](THIRD_PARTY_NOTICES.md).
