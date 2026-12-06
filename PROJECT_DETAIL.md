# UltimateGuns 仕様書 (`PROJECT_DETAIL.md`)

## 1. 概要
**UltimateGuns** は、Minecraft **26.2**（Paper API `26.2.build.135-stable` / Java 25）向けに開発された本格銃器プラグインです。  
独自リソースパックによる3D銃モデル、極座標サンプリングによるショットガン散弾、移動・視点速度に応じた動的スプレッド、マガジン分離・弾込めシステム、アンチチート安全な反動処理を備えています。

---

## 2. 対応環境・ビルド要件
- **Minecraft / Paper**: 26.2 (`api-version: '26.2'`)
- **Java**: Java 25 LTS（`maven.compiler.release=25`）
- **リソースパック形式**: `pack_format: 88`（`supported_formats: [22, 99]`）
- **ビルドコマンド**（Windows PowerShell）:
  ```powershell
  $env:JAVA_HOME = 'C:\Program Files\Java\jdk-25.0.4'
  & 'C:\maven\bin\mvn.cmd' clean package
  ```
- **生成物**:
  - `target/UltimateGuns-1.0.0.jar`（プラグイン本体）
  - `target/UltimateGuns-ResourcePack.zip` およびルート直下の `UltimateGuns-ResourcePack.zip`

---

## 3. ディレクトリ構成
- `src/main/java/com/example/ultimateguns/`
  - `UltimateGuns.java`: メインクラス・ライフサイクル・設定バージョン管理（更新時は `config.yml.bak` へ自動バックアップ）
  - `command/GunsCommand.java`: `/guns`（エイリアス: `/gun`, `/ug`）コマンド実装
  - `gun/`: `GunType`, `AmmoType`, `GunData`, `GunManager`, `GunItem`
  - `listener/`: `GunShootListener`, `ReloadListener`, `CraftingListener`, `RecipeUnlockListener`
  - `manager/`: `AmmoManager`, `CooldownManager`, `ReloadManager`, `RecipeManager`
  - `physics/`: `ShotgunPolarDispersion`, `WeaponSpreadManager`
  - `util/`: `MessageUtil`, `ParticleUtil`
- `src/main/resources/`
  - `plugin.yml`, `config.yml`, `resourcepack/`（`pack.mcmeta`, モデル・アイテム定義・テクスチャ）
- `src/test/java/com/example/ultimateguns/`
  - JUnit 5 単体テスト

---

## 4. 銃種・弾薬・リロード仕様

### 4.1 実装されている銃種 (`GunType`)
| 設定キー | 表示名 | 弾薬種 | 発射方式 | リロード方式 |
| :--- | :--- | :--- | :--- | :--- |
| `pistol` | 拳銃 (Pistol) | `PISTOL_AMMO` | HitScan (セミオート) | マガジン交換式 |
| `shotgun` | ショットガン (Shotgun) | `SHOTGUN_AMMO` | HitScan 極座標散弾 (10ペレット) | 1発ずつ装填 (中断射撃可) |
| `sniper` | スナイパーライフル (Sniper) | `SNIPER_AMMO` | HitScan (長射程・高ヘッドショット倍率) | マガジン交換式 |
| `smg` | SMG (Sub Machine Gun) | `SMG_AMMO` | HitScan (自動連射タスク) | マガジン交換式 |
| `rpg7` | RPG-7 | `RPG_AMMO` | 直進ロケット弾＋爆発 | 1発装填式 |
| `grenade_launcher` | グレネードランチャー | `GRENADE_AMMO` | 物理放物線＋跳弾＋爆発 (最大3秒) | 1発ずつ装填 (中断射撃可) |

### 4.2 弾薬・マガジンシステム (`AmmoType`)
- **マガジン式弾薬** (`PISTOL_AMMO`, `SNIPER_AMMO`, `SMG_AMMO`):
  - 残弾数を `PersistentDataContainer`（`mag_ammo`, `mag_max_ammo`）で保持します。
  - 残弾が1発以上入っているマガジンはスタック不可（最大1個）、空マガジンは最大64個までスタック可能です。
  - **弾込め**: マガジンをメインハンドに持ち `Shift + 右クリック` でインベントリ内の対応弾丸（`BULLET_9MM` / `BULLET_50BMG`）を即時装填します。
  - **マガジン統合クラフト**: 作業台に同じ種類の半端なマガジンを2つ置くと、残弾を1つにまとめられます。
  - **タクティカルリロード**: 残弾が残った状態でリロードすると、抜いた旧マガジンに残弾数を記録したままインベントリへ返却します（満杯時は足元にドロップ）。

### 4.3 操作・安全性・バグ対策仕様
- **発砲**: メインハンドに銃を持って `右クリック`（オフハンド持ちでのバニラクロスボウ射撃は無効化）。
- **リロード**: メインハンドに銃を持って `Shift + 右クリック`（残弾0時は自動開始）。リロード中にスロット切替・ドロップ・死亡した場合は安全に中断され、アイテム名・モデル・クールダウン表示が復元されます。
- **バニラ加工制限**: 銃本体や弾薬・マガジンは、バニラの修理クラフト・金床・砥石・エンチャント台で加工できません。
- **ターゲット判定**: 防具立て（`ArmorStand`）や死亡済みエンティティは射撃・爆発判定から除外されます。爆発ダメージは爆心地から対象へのブロック遮蔽判定を行い、壁貫通を防止します。
- **動的スプレッド**: `WeaponSpreadManager` により、`PlayerMoveEvent` の座標差分から水平移動を検出し、静止・スニーク・歩行・ダッシュ・空中・視点移動速度に応じた精度変化を計算します。

---

## 5. クラフトレシピ (`RecipeManager`)
プレイヤー参加時に自動でレシピブックへ解放されます：
- **ピストル用空マガジン x3**: 縦1列（鉄塊 / 鉄インゴット / 鉄インゴット）
- **SMG用空マガジン x3**: 2列（鉄塊x2 / 鉄インゴットx4）
- **スナイパー用空マガジン x2**: 定形（`I I` / `I I` / `NIN`）
- **12ゲージ散弾 x8**: 不定形（鉄インゴットx4 + 火薬x4 + 紙x1）
- **9mm弾 x16**: 不定形（銅インゴットx2 + 火薬x2 + 鉄塊x1）
- **.50 BMG弾 x8**: 不定形（銅インゴットx3 + 火薬x4 + 鉄インゴットx1）

---

## 6. コマンド・権限 (`plugin.yml`)
- `/guns give <銃種> [プレイヤー]` (`ultimateguns.give`)
- `/guns ammo <弾薬種> [数量] [プレイヤー]` (`ultimateguns.give`)
- `/guns mag <マガジン種> [数量] [full/empty/弾数] [プレイヤー]` (`ultimateguns.give`)
- `/guns list` (`ultimateguns.use`)
- `/guns reload [force]` (`ultimateguns.reload`)
