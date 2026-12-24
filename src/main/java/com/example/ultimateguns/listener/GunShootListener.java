package com.example.ultimateguns.listener;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.GunData;
import com.example.ultimateguns.gun.GunType;
import com.example.ultimateguns.physics.BallisticsUtil;
import com.example.ultimateguns.physics.ShotgunPolarDispersion;
import com.example.ultimateguns.util.ParticleUtil;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 右クリックで銃を発砲するリスナー (HitScan / RayTrace / Projectile 方式)
 */
public class GunShootListener implements Listener {

    private final UltimateGuns plugin;
    private final Map<UUID, Long> lastRightClickTime = new ConcurrentHashMap<>();
    private final Map<UUID, BukkitTask> autoFireTasks = new ConcurrentHashMap<>();
    private final Map<UUID, Set<BukkitTask>> delayedEffectTasks = new ConcurrentHashMap<>();
    private final Set<UUID> activeGunDamage = ConcurrentHashMap.newKeySet();
    private final Set<Item> activeGrenades = ConcurrentHashMap.newKeySet();

    public GunShootListener(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    /**
     * プレイヤー退出時に連射タスク・遅延サウンドタスクを停止する
     */
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        cleanupPlayer(event.getPlayer().getUniqueId());
    }

    /**
     * 指定プレイヤーの連射タスク・遅延演出タスク・ダメージ中フラグをクリーンアップする
     */
    public void cleanupPlayer(UUID uuid) {
        cancelAutoFire(uuid);
        cancelDelayedEffects(uuid);
        activeGunDamage.remove(uuid);
    }

    /**
     * 指定プレイヤーの遅延サウンド・コッキング演出タスクをすべてキャンセルする
     */
    public void cancelDelayedEffects(UUID uuid) {
        Set<BukkitTask> tasks = delayedEffectTasks.remove(uuid);
        if (tasks != null) {
            for (BukkitTask task : tasks) {
                if (task != null) {
                    task.cancel();
                }
            }
        }
    }

    /**
     * プレイヤー紐づきの遅延タスクを登録し、完了時に自動除去する
     */
    private void scheduleDelayedEffect(UUID uuid, long delayTicks, Runnable action) {
        Set<BukkitTask> tasks = delayedEffectTasks.computeIfAbsent(uuid, k -> ConcurrentHashMap.newKeySet());
        final BukkitTask[] holder = new BukkitTask[1];
        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    action.run();
                } finally {
                    Set<BukkitTask> current = delayedEffectTasks.get(uuid);
                    if (current != null && holder[0] != null) {
                        current.remove(holder[0]);
                    }
                }
            }
        }.runTaskLater(plugin, delayTicks);
        holder[0] = task;
        tasks.add(task);
    }

    /**
     * プラグイン無効化時に全連射タスク・遅延演出タスク・残存グレネードをクリーンアップする
     */
    public void cleanupAll() {
        for (BukkitTask task : autoFireTasks.values()) {
            if (task != null) task.cancel();
        }
        autoFireTasks.clear();
        lastRightClickTime.clear();

        for (Set<BukkitTask> tasks : delayedEffectTasks.values()) {
            for (BukkitTask task : tasks) {
                if (task != null) task.cancel();
            }
        }
        delayedEffectTasks.clear();
        activeGunDamage.clear();

        for (Item grenade : activeGrenades) {
            if (grenade != null && !grenade.isDead()) {
                grenade.remove();
            }
        }
        activeGrenades.clear();
    }

    /**
     * 銃アイテムがバニラのクロスボウとして矢を発射するのを完全に防止する（オフハンド持ち悪用対策）
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityShootBow(EntityShootBowEvent event) {
        if (plugin.getGunItem().isGun(event.getBow())) {
            event.setCancelled(true);
        }
    }

    /**
     * 飛翔中のグレネード弾がホッパー等に吸い込まれるのを防止する
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHopperPickup(InventoryPickupItemEvent event) {
        if (activeGrenades.contains(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        // プレイヤーが銃を持って直接殴った場合（左クリック攻撃・近接攻撃判定 ENTITY_ATTACK）はキャンセルする
        if (event.getDamager() instanceof Player player && event.getCause() == DamageCause.ENTITY_ATTACK) {
            if (activeGunDamage.contains(player.getUniqueId())) {
                return;
            }
            ItemStack mainHand = player.getInventory().getItemInMainHand();
            if (plugin.getGunItem().isGun(mainHand)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();

        // オフハンドでの右クリック時、銃または弾薬が関係していればバニラ動作をキャンセルして終了
        if (event.getHand() == EquipmentSlot.OFF_HAND) {
            ItemStack offHand = player.getInventory().getItemInOffHand();
            ItemStack mainHand = player.getInventory().getItemInMainHand();
            if (plugin.getGunItem().isGun(offHand) || plugin.getGunItem().isAmmo(offHand)
                    || plugin.getGunItem().isGun(mainHand) || plugin.getGunItem().isAmmo(mainHand)) {
                event.setCancelled(true);
            }
            return;
        }

        // 右クリックのみ処理（スニーク中＝ADS中もそのまま射撃可能）
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = player.getInventory().getItemInMainHand();

        // 銃を持っているか確認
        if (!plugin.getGunItem().isGun(item)) return;

        // イベントをキャンセル（ブロック設置などを防ぐ）
        event.setCancelled(true);

        // 銃種と銃データの取得
        GunType gunType = plugin.getGunItem().getGunType(item);
        if (gunType == null) return;

        GunData data = plugin.getGunManager().getGunData(gunType);
        if (data == null) return;

        // 使用権限確認
        if (!player.hasPermission("ultimateguns.use")) {
            plugin.getHudManager().sendNotice(player, "&c✖ 銃を使用する権限がありません。");
            return;
        }

        // リロード中チェック (今手に持っている銃種がリロード中か確認する)
        if (plugin.getReloadManager().isReloading(player.getUniqueId(), gunType)) {
            int currentAmmo = plugin.getGunItem().getAmmoCount(item);
            if (data.isIncrementalReload() && currentAmmo > 0) {
                plugin.getReloadManager().cancelReload(player.getUniqueId(), gunType);
                plugin.getAdsManager().updateAdsState(player, player.isSneaking(), item);
            } else {
                plugin.getHudManager().sendNotice(player, "&c⚠ リロード中は発砲できません！", 700L);
                return;
            }
        }

        // 銃種別クールダウンチェック
        if (plugin.getCooldownManager().isOnCooldown(player.getUniqueId(), gunType)) {
            return;
        }

        // 弾数チェック（弾切れ時は発射ボタンでも即リロード開始）
        int ammoCount = plugin.getGunItem().getAmmoCount(item);
        if (ammoCount <= 0) {
            plugin.getReloadManager().startReload(player, gunType, item);
            if (!plugin.getReloadManager().isReloading(player.getUniqueId(), gunType)) {
                player.playSound(player.getLocation(), Sound.BLOCK_DISPENSER_FAIL, 1.0f, 1.5f);
            }
            return;
        }

        // SMGの場合は連射タスクを開始または継続する
        if (gunType == GunType.SMG) {
            startOrUpdateAutoFire(player, gunType);
        }

        // 発砲処理
        shoot(player, item, gunType, data, ammoCount);
    }

    /**
     * SMGなど連射武器の自動連射タスクを開始または更新する
     */
    private void startOrUpdateAutoFire(Player player, GunType gunType) {
        UUID uuid = player.getUniqueId();
        lastRightClickTime.put(uuid, System.currentTimeMillis());

        if (autoFireTasks.containsKey(uuid) && !autoFireTasks.get(uuid).isCancelled()) {
            return;
        }

        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                Player p = plugin.getServer().getPlayer(uuid);
                if (p == null || !p.isOnline() || p.isDead()) {
                    cancelAutoFire(uuid);
                    return;
                }
                Long lastClick = lastRightClickTime.get(uuid);
                // 最後に右クリックパケットを受信してから250ms以上経過していたらホールド解除とみなす
                if (lastClick == null || System.currentTimeMillis() - lastClick > 250L) {
                    cancelAutoFire(uuid);
                    return;
                }
                ItemStack mainItem = p.getInventory().getItemInMainHand();
                if (!plugin.getGunItem().isGun(mainItem) || plugin.getGunItem().getGunType(mainItem) != gunType) {
                    cancelAutoFire(uuid);
                    return;
                }
                if (plugin.getReloadManager().isReloading(uuid, gunType)) {
                    return;
                }
                if (plugin.getCooldownManager().isOnCooldown(uuid, gunType)) {
                    return;
                }
                GunData data = plugin.getGunManager().getGunData(gunType);
                if (data == null) {
                    cancelAutoFire(uuid);
                    return;
                }
                int currentAmmo = plugin.getGunItem().getAmmoCount(mainItem);
                if (currentAmmo <= 0) {
                    cancelAutoFire(uuid);
                    plugin.getReloadManager().startReload(p, gunType, mainItem);
                    if (!plugin.getReloadManager().isReloading(uuid, gunType)) {
                        p.playSound(p.getLocation(), Sound.BLOCK_DISPENSER_FAIL, 1.0f, 1.5f);
                    }
                    return;
                }
                shoot(p, mainItem, gunType, data, currentAmmo);
            }
        }.runTaskTimer(plugin, 1L, 1L);

        autoFireTasks.put(uuid, task);
    }

    private void cancelAutoFire(UUID uuid) {
        BukkitTask task = autoFireTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
        lastRightClickTime.remove(uuid);
    }

    /**
     * 実際の発砲処理
     */
    private void shoot(Player player, ItemStack gunItem, GunType gunType, GunData data, int ammoCount) {
        UUID playerUuid = player.getUniqueId();

        // 銃種別クールダウン設定
        plugin.getCooldownManager().setCooldown(playerUuid, gunType, data.getCooldownTicks());

        // クールダウン完了時のカチッ音フィードバック（持ち替え・死亡・リロード開始時は自動キャンセル）
        if (data.getCooldownTicks() > 10) {
            scheduleDelayedEffect(playerUuid, data.getCooldownTicks(), () -> {
                Player p = plugin.getServer().getPlayer(playerUuid);
                if (p != null && p.isOnline() && !p.isDead()
                        && !plugin.getCooldownManager().isOnCooldown(playerUuid, gunType)
                        && !plugin.getReloadManager().isReloading(playerUuid, gunType)) {
                    ItemStack held = p.getInventory().getItemInMainHand();
                    if (plugin.getGunItem().isGun(held) && plugin.getGunItem().getGunType(held) == gunType) {
                        String soundName = plugin.getConfig().getString("effects.cooldown-finish-sound", "BLOCK_LEVER_CLICK");
                        Sound finishSound = ParticleUtil.resolveSound(soundName);
                        if (finishSound != null) {
                            p.playSound(p.getLocation(), finishSound, 1.0f, 1.3f);
                        }
                    }
                }
            });
        }

        // 弾数を減らす
        plugin.getGunItem().setAmmoCount(gunItem, ammoCount - data.getAmmoPerShot());

        // スニークADS中か判定（弾道原点やエフェクトに反映）
        boolean isAiming = plugin.getAdsManager().isAiming(player);

        // 発砲サウンド・設定パーティクル再生（設定ファイルのマズルフラッシュ／煙強さをリアルタイム反映）
        float volume = (float) plugin.getConfig().getDouble("effects.shoot-volume", 1.0);
        float pitch  = (float) plugin.getConfig().getDouble("effects.shoot-pitch", 1.0);
        ParticleUtil.EffectLevel flashLevel = ParticleUtil.parseEffectLevel(
                plugin.getConfig().getString("effects.muzzle-flash-level", "NORMAL"), ParticleUtil.EffectLevel.NORMAL);
        ParticleUtil.EffectLevel smokeLevel = ParticleUtil.parseEffectLevel(
                plugin.getConfig().getString("effects.muzzle-smoke-level", "NORMAL"), ParticleUtil.EffectLevel.NORMAL);
        ParticleUtil.EffectLevel adsSelfLevel = ParticleUtil.parseEffectLevel(
                plugin.getConfig().getString("effects.ads-self-muzzle-level", "LOW"), ParticleUtil.EffectLevel.LOW);

        ParticleUtil.playShootEffect(player, data.getSoundShoot(), data.getParticleShoot(),
                volume, pitch, isAiming, smokeLevel, adsSelfLevel, plugin.getLogger());

        // ADS状態・設定強さに応じたマズルフラッシュ＆銃煙を表示（ADS中は本人視点のみ上限キャップ適用）
        Location muzzleLocation = ParticleUtil.getMuzzleLocation(player, isAiming);
        ParticleUtil.playMuzzleFlash(player, muzzleLocation, gunType, isAiming,
                flashLevel, smokeLevel, adsSelfLevel, plugin.getLogger());

        // スニークADS中または地上静止時はADS扱いにし、動的スプレッドを算出
        boolean isMoving = plugin.getWeaponSpreadManager().isMovingHorizontally(player);
        boolean isAds = isAiming || (player.isOnGround() && !isMoving);
        double finalSpread = plugin.getWeaponSpreadManager().calculateFinalSpread(player, isAds, data);

        boolean falloffEnabled = plugin.getConfig().getBoolean("damage.falloff-enabled", true);
        double falloffRate = plugin.getConfig().getDouble("damage.falloff-rate", 0.5);

        // 発砲方式の分岐
        if (gunType == GunType.SHOTGUN) {
            ShotgunPolarDispersion.shootShotgun(player, data, muzzleLocation, finalSpread, activeGunDamage, falloffEnabled, falloffRate, isAiming);
        } else if (gunType == GunType.RPG7) {
            shootRpgProjectile(player, data, muzzleLocation, finalSpread);
        } else if (gunType == GunType.GRENADE_LAUNCHER) {
            shootGrenadeProjectile(player, data, muzzleLocation, finalSpread);
        } else {
            int pellets = Math.max(1, data.getPellets());
            for (int i = 0; i < pellets; i++) {
                performHitScan(player, data, muzzleLocation, finalSpread, isAiming, smokeLevel);
            }
        }

        // 反動（リコイル）適用
        if (data.getRecoilPitch() > 0 || data.getRecoilYaw() > 0) {
            if (plugin.getConfig().getBoolean("effects.enable-knockback-recoil", false) && player.isOnGround()) {
                double strength = plugin.getConfig().getDouble("effects.knockback-recoil-strength", 0.08) * (data.getRecoilPitch() / 2.0);
                if (strength > 0) {
                    Vector recoilVec = player.getEyeLocation().getDirection().clone().multiply(-strength);
                    recoilVec.setY(recoilVec.getY() * 0.5);
                    player.setVelocity(player.getVelocity().add(recoilVec));
                }
            }

            if (plugin.getConfig().getBoolean("effects.enable-camera-recoil", false)) {
                float newPitch = player.getLocation().getPitch() - data.getRecoilPitch();
                float yawDelta = (float) ((Math.random() - 0.5) * 2.0 * data.getRecoilYaw());
                float newYaw = player.getLocation().getYaw() + yawDelta;
                player.setRotation(newYaw, Math.max(-90.0f, newPitch));
            }
        }

        // 残弾が0になった場合自動でリロードを開始する
        if (ammoCount - data.getAmmoPerShot() <= 0) {
            plugin.getReloadManager().startReload(player, gunType, gunItem);
        } else if (gunType == GunType.SHOTGUN) {
            // ショットガンのポンプアクション（コッキング）演出
            if (data.getCustomModelDataEmpty() > 0) {
                ItemMeta meta = gunItem.getItemMeta();
                if (meta != null) {
                    plugin.getGunItem().applyCustomModelData(meta, data.getCustomModelDataEmpty());
                    gunItem.setItemMeta(meta);
                }
            }

            long cdTicks = data.getCooldownTicks();
            long soundOpenTick = Math.max(1, cdTicks / 3);
            long soundCloseTick = Math.max(2, (cdTicks * 2) / 3);

            scheduleDelayedEffect(playerUuid, soundOpenTick, () -> {
                Player p = plugin.getServer().getPlayer(playerUuid);
                if (p != null && p.isOnline() && !p.isDead()) {
                    p.playSound(p.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_OPEN, 0.7f, 1.4f);
                    p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 0.6f, 1.2f);
                }
            });

            scheduleDelayedEffect(playerUuid, soundCloseTick, () -> {
                Player p = plugin.getServer().getPlayer(playerUuid);
                if (p != null && p.isOnline() && !p.isDead()) {
                    p.playSound(p.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 0.7f, 1.3f);
                }
            });

            // 次の弾の準備完了時に通常モデルへ戻す（持ち替え後もインベントリ内のショットガンを復元するため通常のrunTaskLaterを使用）
            new BukkitRunnable() {
                @Override
                public void run() {
                    Player p = plugin.getServer().getPlayer(playerUuid);
                    if (p != null && p.isOnline()) {
                        for (ItemStack item : p.getInventory().getContents()) {
                            if (plugin.getGunItem().isGun(item) && plugin.getGunItem().getGunType(item) == GunType.SHOTGUN) {
                                if (!plugin.getReloadManager().isReloadingItem(item)) {
                                    int currentAmmo = plugin.getGunItem().getAmmoCount(item);
                                    if (currentAmmo > 0 && data.getCustomModelData() > 0) {
                                        ItemMeta meta = item.getItemMeta();
                                        if (meta != null && plugin.getGunItem().getCustomModelDataValue(meta) != data.getCustomModelData()) {
                                            plugin.getGunItem().applyCustomModelData(meta, data.getCustomModelData());
                                            item.setItemMeta(meta);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }.runTaskLater(plugin, cdTicks);
        }
    }

    /**
     * 有効な射撃ターゲット（防具立て・死亡済み・クリエイティブ/スペクテイター・発砲者自身を除外）か判定する
     */
    public static boolean isValidLivingTarget(Entity entity, Player shooter) {
        if (entity == shooter || !(entity instanceof LivingEntity living)) {
            return false;
        }
        if (living instanceof ArmorStand || living.isDead()) {
            return false;
        }
        if (living instanceof Player targetPlayer) {
            GameMode mode = targetPlayer.getGameMode();
            if (mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR) {
                return false;
            }
        }
        return true;
    }

    /**
     * PvP保護等でダメージがキャンセルされたかを検知しつつ銃ダメージを適用する
     * @return ダメージが実際に通過した場合はtrue、保護プラグイン等でキャンセルされた場合はfalse
     */
    public static boolean applyGunDamage(LivingEntity target, Player shooter, double damage, Set<UUID> activeGunDamage) {
        int prevNoDamage = target.getNoDamageTicks();
        double beforeEffectiveHp = target.getHealth() + target.getAbsorptionAmount();
        target.setNoDamageTicks(0);

        try {
            activeGunDamage.add(shooter.getUniqueId());
            target.damage(damage, shooter);
        } finally {
            activeGunDamage.remove(shooter.getUniqueId());
        }

        boolean applied = target.isDead()
                || target.getNoDamageTicks() > 0
                || (target.getHealth() + target.getAbsorptionAmount() < beforeEffectiveHp - 1e-6);

        if (!applied) {
            target.setNoDamageTicks(prevNoDamage);
            return false;
        }

        target.setKiller(shooter);
        target.setNoDamageTicks(0);
        return true;
    }

    /**
     * RayTrace による HitScan 判定
     * 草・花などの通過可能ブロックは全銃で貫通し、対物ライフル（スナイパー）は木材類も最大3ブロックまで貫通する
     */
    private void performHitScan(Player player, GunData data, Location muzzleLocation, double spread,
                                boolean isAiming, ParticleUtil.EffectLevel smokeLevel) {
        Location eyeLocation = player.getEyeLocation();
        World world = eyeLocation.getWorld();
        if (world == null) return;

        Vector direction = eyeLocation.getDirection().clone();

        if (spread > 0) {
            direction.add(new Vector(
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0
            )).normalize();
        }

        Location currentOrigin = eyeLocation.clone();
        double remainingRange = data.getRange();
        int penetratedWood = 0;
        boolean canPierceWood = BallisticsUtil.canPenetrateWood(data.getType());

        while (remainingRange > 0.1) {
            RayTraceResult result = world.rayTrace(
                    currentOrigin,
                    direction,
                    remainingRange,
                    FluidCollisionMode.NEVER,
                    true,
                    0.1,
                    entity -> isValidLivingTarget(entity, player)
            );

            if (result == null) {
                Location endLoc = eyeLocation.clone().add(direction.clone().multiply(data.getRange()));
                ParticleUtil.playBulletTrail(muzzleLocation, endLoc, data.getType(), isAiming, smokeLevel);
                return;
            }

            if (result.getHitEntity() instanceof LivingEntity target) {
                Location hitLocation = result.getHitPosition().toLocation(world);

                double distance = eyeLocation.distance(hitLocation);
                double finalDamage = calculateFalloffDamage(data.getDamage(), distance, data.getRange());
                finalDamage = BallisticsUtil.calculatePenetratedDamage(finalDamage, penetratedWood);

                double hitHeight = hitLocation.getY() - target.getLocation().getY();
                boolean isHeadshot = hitHeight >= target.getEyeHeight() * 0.75;

                if (isHeadshot && data.getHeadshotMultiplier() > 1.0) {
                    finalDamage *= data.getHeadshotMultiplier();
                }

                // 先にダメージを適用し、PvP保護等でキャンセルされなかった場合のみヒット演出を再生
                if (applyGunDamage(target, player, finalDamage, activeGunDamage)) {
                    if (isHeadshot && data.getHeadshotMultiplier() > 1.0) {
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.0f, 1.5f);
                        ParticleUtil.playHeadshotEffect(hitLocation);
                    } else {
                        ParticleUtil.playEntityHitEffect(hitLocation);
                    }
                }
                ParticleUtil.playBulletTrail(muzzleLocation, hitLocation, data.getType(), isAiming, smokeLevel);
                return;
            }

            if (result.getHitBlock() != null) {
                Block hitBlock = result.getHitBlock();
                Location blockHit = result.getHitPosition().toLocation(world);
                ParticleUtil.playBlockHitEffect(blockHit, hitBlock);

                // 対物ライフル（スナイパー）は木材類に命中した場合、木片を散らしつつ貫通して継続追跡する
                if (canPierceWood
                        && penetratedWood < BallisticsUtil.SNIPER_MAX_WOOD_PENETRATIONS
                        && BallisticsUtil.isWoodMaterial(hitBlock.getType())) {
                    penetratedWood++;
                    Location exitOrigin = advancePastBlockCollision(blockHit, direction, hitBlock);
                    double traveled = currentOrigin.distance(exitOrigin);
                    if (traveled < 0.05) {
                        traveled = 0.2;
                        exitOrigin = blockHit.clone().add(direction.clone().multiply(0.2));
                    }
                    remainingRange -= traveled;
                    currentOrigin = exitOrigin;
                    continue;
                }

                ParticleUtil.playBulletTrail(muzzleLocation, blockHit, data.getType(), isAiming, smokeLevel);
                return;
            }
            break;
        }

        ParticleUtil.playBulletTrail(muzzleLocation, currentOrigin, data.getType(), isAiming, smokeLevel);
    }

    /**
     * 貫通対象のブロックの当たり判定（ドア・階段・ハーフブロック等の薄型形状含む）を抜けた直後の座標を返す
     */
    private Location advancePastBlockCollision(Location hitPos, Vector direction, Block hitBlock) {
        Location probe = hitPos.clone().add(direction.clone().multiply(0.05));
        int bx = hitBlock.getX();
        int by = hitBlock.getY();
        int bz = hitBlock.getZ();
        var boxes = hitBlock.getCollisionShape().getBoundingBoxes();

        for (int i = 0; i < 20; i++) {
            boolean insideSameBlock = probe.getBlockX() == bx && probe.getBlockY() == by && probe.getBlockZ() == bz;
            if (!insideSameBlock) {
                return probe;
            }
            if (!boxes.isEmpty()) {
                boolean insideAnyBox = false;
                for (BoundingBox box : boxes) {
                    if (box.clone().shift(bx, by, bz).contains(probe.toVector())) {
                        insideAnyBox = true;
                        break;
                    }
                }
                if (!insideAnyBox) {
                    return probe;
                }
            }
            probe.add(direction.clone().multiply(0.10));
        }
        return probe;
    }

    private double calculateFalloffDamage(double baseDamage, double distance, double maxRange) {
        boolean falloffEnabled = plugin.getConfig().getBoolean("damage.falloff-enabled", true);
        double falloffRate = plugin.getConfig().getDouble("damage.falloff-rate", 0.5);
        return ShotgunPolarDispersion.calculateFalloffDamage(baseDamage, distance, maxRange, falloffEnabled, falloffRate);
    }

    private void shootRpgProjectile(Player player, GunData data, Location muzzleLocation, double spread) {
        Location eyeLocation = player.getEyeLocation();
        final World world = muzzleLocation.getWorld();
        if (world == null) return;

        Vector direction = eyeLocation.getDirection().clone();

        if (spread > 0) {
            direction.add(new Vector(
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0
            )).normalize();
        }

        double speed = Math.max(0.1, data.getProjectileSpeed());
        int maxTicks = Math.max(1, (int) (data.getRange() / speed));
        Location currentLocation = muzzleLocation.clone();

        new BukkitRunnable() {
            int ticks = 0;
            @Override
            public void run() {
                if (ticks++ > maxTicks || !currentLocation.getChunk().isLoaded()) {
                    this.cancel();
                    return;
                }

                Vector step = direction.clone().multiply(speed);
                RayTraceResult result = world.rayTrace(
                        currentLocation, direction, speed, FluidCollisionMode.NEVER, true, 0.2,
                        entity -> isValidLivingTarget(entity, player)
                );

                if (result != null) {
                    Location hitLoc = result.getHitPosition().toLocation(world);
                    createExplosion(hitLoc, player, data.getDamage());
                    this.cancel();
                    return;
                }

                currentLocation.add(step);
                Particle.DustOptions dust = new Particle.DustOptions(Color.WHITE, 1.5f);
                world.spawnParticle(Particle.DUST, currentLocation, 5, 0.1, 0.1, 0.1, 0.0, dust);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /**
     * 爆発エフェクトと壁貫通防止付きの線形減衰ダメージを与える
     */
    private void createExplosion(Location loc, Player player, double damage) {
        World world = loc.getWorld();
        if (world == null) return;

        world.spawnParticle(Particle.EXPLOSION_EMITTER, loc, 1);
        world.playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 4.0f, 1.0f);

        Location origin = loc.clone().add(0, 0.2, 0);
        double radius = 4.0;
        for (Entity entity : world.getNearbyEntities(loc, radius, radius, radius)) {
            if (!(entity instanceof LivingEntity target) || target instanceof ArmorStand || target.isDead()) {
                continue;
            }
            if (target instanceof Player tp && (tp.getGameMode() == GameMode.CREATIVE || tp.getGameMode() == GameMode.SPECTATOR)) {
                continue;
            }
            Location targetBody = target.getLocation().add(0, target.getHeight() * 0.5, 0);
            Location targetEye = target.getEyeLocation();

            // 爆心地から目線・胴体中心の両方が不透過ブロックに遮られている場合は壁貫通ダメージを防ぐ
            if (isExplosionOccluded(world, origin, targetBody) && isExplosionOccluded(world, origin, targetEye)) {
                continue;
            }

            double distance = targetBody.distance(loc);
            if (distance >= radius) continue;

            double falloffDamage = damage * (1.0 - (distance / radius));
            if (falloffDamage > 0) {
                try {
                    activeGunDamage.add(player.getUniqueId());
                    target.damage(falloffDamage, player);
                } finally {
                    activeGunDamage.remove(player.getUniqueId());
                }
            }
        }
    }

    /**
     * 爆心地から対象ポイントまでの間に不透過ブロックがあるか判定する
     */
    private boolean isExplosionOccluded(World world, Location origin, Location targetPoint) {
        Vector toTarget = targetPoint.toVector().subtract(origin.toVector());
        double dist = toTarget.length();
        if (dist <= 0.05) {
            return false;
        }
        RayTraceResult blockHit = world.rayTraceBlocks(
                origin,
                toTarget.normalize(),
                dist,
                FluidCollisionMode.NEVER,
                true
        );
        return blockHit != null && blockHit.getHitBlock() != null;
    }

    private void shootGrenadeProjectile(Player player, GunData data, Location muzzleLocation, double spread) {
        Location eyeLocation = player.getEyeLocation();
        final World world = muzzleLocation.getWorld();
        if (world == null) return;

        Vector direction = eyeLocation.getDirection().clone();

        if (spread > 0) {
            direction.add(new Vector(
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0
            )).normalize();
        }

        ItemStack grenadeBlock = new ItemStack(Material.BLACK_CONCRETE);
        Item grenadeItem = world.dropItem(muzzleLocation, grenadeBlock);
        grenadeItem.setVelocity(direction.multiply(data.getProjectileSpeed() * 2.0));
        grenadeItem.setPickupDelay(Integer.MAX_VALUE);
        grenadeItem.setCanMobPickup(false);
        grenadeItem.setOwner(player.getUniqueId());
        activeGrenades.add(grenadeItem);

        new BukkitRunnable() {
            int ticks = 0;
            @Override
            public void run() {
                if (grenadeItem.isDead() || ticks++ > 60) {
                    if (!grenadeItem.isDead()) {
                        createExplosion(grenadeItem.getLocation(), player, data.getDamage());
                        grenadeItem.remove();
                    }
                    activeGrenades.remove(grenadeItem);
                    this.cancel();
                    return;
                }

                boolean hit = false;
                for (Entity e : grenadeItem.getNearbyEntities(0.6, 0.6, 0.6)) {
                    if (e instanceof LivingEntity living && !(living instanceof ArmorStand) && !living.isDead()) {
                        if (living instanceof Player tp && (tp.getGameMode() == GameMode.CREATIVE || tp.getGameMode() == GameMode.SPECTATOR)) {
                            continue;
                        }
                        if (e.equals(player) && ticks < 5) continue;
                        hit = true;
                        break;
                    }
                }

                if (hit) {
                    createExplosion(grenadeItem.getLocation(), player, data.getDamage());
                    grenadeItem.remove();
                    activeGrenades.remove(grenadeItem);
                    this.cancel();
                } else {
                    World grenadeWorld = grenadeItem.getWorld();
                    grenadeWorld.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, grenadeItem.getLocation(), 1, 0, 0, 0, 0);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }
}
