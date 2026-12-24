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
  - `command/GunsCommand.java`: `/guns`（エイリアス: `/gun`, `/ug`）コマンド実装（`/guns config` 設定編集含む）
  - `config/GunConfigEditor.java`: `config.yml` の検証付きリアルタイム編集（`temp` / `save` / `reset` / `diff` / `list`）
  - `gun/`: `GunType`, `AmmoType`, `GunData`, `GunManager`, `GunItem`
  - `listener/`: `GunShootListener`, `ReloadListener`, `CraftingListener`, `RecipeUnlockListener`
  - `manager/`: `AmmoManager`, `CooldownManager`, `ReloadManager`, `RecipeManager`, `AdsManager`, `HudManager`
  - `physics/`: `ShotgunPolarDispersion`, `WeaponSpreadManager`, `BallisticsUtil`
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
| `enfield_m1861` | M1861 エンフィールド銃 | `BULLET_577` | HitScan (単発高火力・黒色火薬煙) | 前装単発式 (3.5秒) |

### 4.2 弾薬・マガジンシステム (`AmmoType`)
- **マガジン式弾薬** (`PISTOL_AMMO`, `SNIPER_AMMO`, `SMG_AMMO`):
  - 残弾数を `PersistentDataContainer`（`mag_ammo`, `mag_max_ammo`）で保持します。
  - マガジンは残弾数に関わらず同一残弾同士で **最大16個までスタック可能** です（リロード消費・弾込め時は1個ずつ安全に分割処理）。
  - **弾込め**: マガジンをメインハンドに持ち `Fキー` または `Shift + 右クリック` でインベントリ内の対応弾丸（`BULLET_9MM` / `BULLET_50BMG`）を即時装填します。
  - **マガジン統合クラフト**: 作業台に同じ種類の半端なマガジンを2つ置くと、残弾を1つにまとめられます。
  - **タクティカルリロード**: 残弾が残った状態でリロードすると、抜いた旧マガジンに残弾数を記録したままインベントリへ返却します（満杯時は足元にドロップ）。

### 4.3 操作・安全性・HUD仕様
- **発砲**: メインハンドに銃を持って `右クリック`（スニーク ADS 中も射撃可能。オフハンド持ちでのバニラクロスボウ射撃は無効化）。
- **リロード**: メインハンドに銃を持って **`Fキー`**（オフハンド切替イベントをキャンセルして開始）、または **弾切れ時に発射ボタン（右クリック）** を押すことで即リロードを開始します（残弾0になった直後も自動開始）。リロード中にスロット切替・ドロップ・死亡した場合は安全に中断され、モデルとクールダウン表示が復元されます。
- **ADS（覗き込み）**: 銃を持って `Shift`（スニーク）すると ADS 状態になり精度が向上します。
  - `ads-zoom-level > 0` の銃ではポーションエフェクトを使わず、Paper 26.2 の Transient `AttributeModifier`（`ultimateguns:ads_zoom`、NBT非保存）で安全な FOV ズームを適用します。
  - 拳銃・ショットガン・スナイパー・SMG・グレネードランチャー・M1861 エンフィールド銃では、`CustomModelDataComponent` の `flags[0]`（`crossbow.json` の `minecraft:condition`）により一人称モデルが自動的に画面中央構え（`*_ads.json`）へ切り替わります（スロット切替・ドロップ・リロード・死亡・ログアウト時に自動リセット）。
- **リロード傾きポーズ＆インベントリアイコン**: リロード中（`3001`〜`3007`）は銃を傾けて装填動作を表現する専用モデル（`*_reload.json`）に切り替わります。グレネードランチャーの GUI アイコンは平面アイコンモデル（`grenade_launcher_icon.json`）を使用します。
- **武器別弾道・マズル同期・着弾破片演出 (`ParticleUtil`)**:
  - 発砲マズル位置と弾道開始点を腰撃ち／ADS 状態に応じて同期し、ADS 中は目の直前（1.2m）をスキップして視界の妨げを防ぎます。マズルフラッシュは短寿命の `CRIT` 火花＋前方へ素早く抜ける `SMALL_FLAME` で滞留時間を短縮し、銃煙（`CAMPFIRE_COSY_SMOKE` / `SMOKE` / `CLOUD`）は上向きの初速ベクトルを付与して視界から素早く上昇させます。さらに `effects.muzzle-flash-level` / `effects.muzzle-smoke-level`（`NONE` / `LOW` / `NORMAL` / `HIGH`）および `effects.ads-self-muzzle-level`（`NONE` / `LOW` / `NORMAL`）によりリアルタイム調整が可能です。
  - 銃種別の弾道カラー・粒子サイズ（拳銃・SMG の曳光色、スナイパーの白煙＋金曳光、ショットガンの散弾軌跡、M1861 の黒色火薬煙＋白煙トレイル）と最大点数キャップによる長射程自動間引きを備えます。
  - ブロック着弾時には着弾ブロック材質に応じた破片パーティクル（`Particle.BLOCK`）と材質別ヒット音を再生します。
- **アクションバー常時 HUD ＆ 静的アイテム名（非イタリック統一）**: 銃本体のアイテム表示名は常に純粋な銃名のみに固定し、残弾数・予備マガジン数・ADS バッジ・リロード進捗バー・各種通知はすべてアクションバーへ集約しています（チェスト整理用として Lore 末尾の弾数表記のみ維持）。また、すべての銃・弾薬・マガジンのアイテム名および Lore は `TextDecoration.ITALIC = FALSE` を明示設定してデフォルト斜体を解除しています。
- **銃種別独立クールダウン**: `CooldownManager` と Paper 26.2 の `UseCooldownComponent` により、発砲クールダウンおよびリロードゲージが銃種ごとに独立しています。
- **バニラ加工制限**: 銃本体や弾薬・マガジンは、バニラの修理クラフト・金床・砥石・エンチャント台で加工できません。
- **ターゲット判定・貫通・安全性**:
  - 防具立て（`ArmorStand`）・死亡済み・クリエイティブ／スペクテイタープレイヤーは射撃・爆発判定から除外されます。
  - **草・通過可能ブロック貫通**: すべての銃（HitScan・ショットガン散弾・RPG-7）で草・背の高い草・花・シダ・作物・ツルなどの通過可能ブロックを貫通します。
  - **対物ライフル（スナイパー）木材貫通**: `.50 BMG` を撃つスナイパーライフルは、木材・原木・木製ドア・トラップドア・フェンス・階段・チェスト・樽・本棚などの木材類に命中すると木片パーティクルを飛ばしながら最大3ブロックまで貫通し、背後のターゲットへ命中します（1ブロック貫通ごとにダメージ85%維持）。
  - 爆発ダメージは爆心地から対象へのブロック遮蔽判定を行い壁貫通を防止し、PvP保護等でダメージがキャンセルされた場合はヒット演出を抑制します。
- **動的スプレッド ＆ ADS 精度向上**: `WeaponSpreadManager` により、`PlayerMoveEvent` の座標差分から水平移動を検出し、静止・スニーク ADS・歩行・ダッシュ・空中・視点移動速度に応じた精度変化を計算します。ADS（`Shift` 覗き込み）中は `ads.spread-multiplier`（既定 `0.35`）により基礎ブレが約 1/3 まで集弾し、スニーク歩行ペナルティが免除され、視点移動ペナルティも `ads.look-penalty-multiplier`（既定 `0.5`）で軽減されます。

---

## 5. クラフトレシピ (`RecipeManager`)
プレイヤー参加時に自動でレシピブックへ解放されます：
- **ピストル用空マガジン x3**: 縦1列（鉄塊 / 鉄インゴット / 鉄インゴット）
- **SMG用空マガジン x3**: 2列（鉄塊x2 / 鉄インゴットx4）
- **スナイパー用空マガジン x2**: 定形（`I I` / `I I` / `NIN`）
- **12ゲージ散弾 x8**: 不定形（鉄インゴットx4 + 火薬x4 + 紙x1）
- **9mm弾 x16**: 不定形（銅インゴットx2 + 火薬x2 + 鉄塊x1）
- **.50 BMG弾 x8**: 不定形（銅インゴットx3 + 火薬x4 + 鉄インゴットx1）
- **.577 紙薬莢（ミニエー弾） x8**: 不定形（鉄インゴットx2 + 火薬x3 + 紙x2）

---

## 6. コマンド・権限 (`plugin.yml`)
- `/guns give <銃種> [プレイヤー]` (`ultimateguns.give`)
- `/guns ammo <弾薬種> [数量] [プレイヤー]` (`ultimateguns.give`)
- `/guns mag <マガジン種> [数量] [full/empty/弾数] [プレイヤー]` (`ultimateguns.give`)
- `/guns config <list|get|info|edit|reset|diff|save|help>` (`ultimateguns.config` / `ultimateguns.reload`): ゲーム内から `config.yml` を検証付きで一時変更（`temp`）・永続保存（`save`）・リセット
- `/guns list` (`ultimateguns.use`)
- `/guns reload [force]` (`ultimateguns.reload`)
