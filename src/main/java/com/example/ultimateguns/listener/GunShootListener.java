package com.example.ultimateguns.listener;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.GunData;
import com.example.ultimateguns.gun.GunType;
import com.example.ultimateguns.util.MessageUtil;
import com.example.ultimateguns.util.ParticleUtil;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Arrow;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.player.PlayerInteractEvent;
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
 * 右クリックで銃を発砲するリスナー (HitScan / RayTrace 方式)
 */
public class GunShootListener implements Listener {

    private final UltimateGuns plugin;
    private final Map<UUID, Long> lastRightClickTime = new ConcurrentHashMap<>();
    private final Map<UUID, BukkitTask> autoFireTasks = new ConcurrentHashMap<>();
    private final Set<UUID> activeGunDamage = ConcurrentHashMap.newKeySet();

    public GunShootListener(UltimateGuns plugin) {
        this.plugin = plugin;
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
        // オフハンドのイベントは無視
        if (event.getHand() == EquipmentSlot.OFF_HAND) return;

        // 右クリックのみ処理
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();

        // 銃を持っているか確認
        if (!plugin.getGunItem().isGun(item)) return;

        // イベントをキャンセル（ブロック設置などを防ぐ）
        event.setCancelled(true);

        // Shift+右クリック = リロード
        if (player.isSneaking()) {
            GunType gunType = plugin.getGunItem().getGunType(item);
            if (gunType == null) return;
            plugin.getReloadManager().startReload(player, gunType, item);
            return;
        }

        // 銃種と銃データの取得
        GunType gunType = plugin.getGunItem().getGunType(item);
        if (gunType == null) return;

        GunData data = plugin.getGunManager().getGunData(gunType);
        if (data == null) return;

        // 使用権限確認
        if (!player.hasPermission("ultimateguns.use")) {
            MessageUtil.sendActionBar(player, "&c✖ 銃を使用する権限がありません。");
            return;
        }

        // リロード中チェック (今手に持っている銃種がリロード中か確認する)
        if (plugin.getReloadManager().isReloading(player.getUniqueId(), gunType)) {
            // インクリメンタルリロードで現在すでに装填済みの弾がある場合は、リロードを中断して即座に射撃を許可する
            int currentAmmo = plugin.getGunItem().getAmmoCount(item);
            if (data.isIncrementalReload() && currentAmmo > 0) {
                plugin.getReloadManager().cancelReload(player.getUniqueId(), gunType);
            } else {
                MessageUtil.sendActionBar(player, "&c⚠ リロード中は発砲できません！");
                return;
            }
        }

        // クールダウンチェック
        if (plugin.getCooldownManager().isOnCooldown(player.getUniqueId())) {
            return; // サイレントに無視（連打防止）
        }

        // 弾数チェック
        int ammoCount = plugin.getGunItem().getAmmoCount(item);
        if (ammoCount <= 0) {
            MessageUtil.sendActionBar(player, "&c⚠ 弾切れ！ &7[ &eShift+右クリック &7でリロード ]");
            // 空撃ち音
            player.playSound(player.getLocation(), Sound.BLOCK_DISPENSER_FAIL, 1.0f, 1.5f);
            return;
        }

        // SMGの場合は連射タスクを開始または継続する（クライアントの右クリック連打制限4tickを超えて高速連射させる）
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
                if (plugin.getCooldownManager().isOnCooldown(uuid)) {
                    return;
                }
                GunData data = plugin.getGunManager().getGunData(gunType);
                if (data == null) {
                    cancelAutoFire(uuid);
                    return;
                }
                int currentAmmo = plugin.getGunItem().getAmmoCount(mainItem);
                if (currentAmmo <= 0) {
                    MessageUtil.sendActionBar(p, "&c⚠ 弾切れ！ &7[ &eShift+右クリック &7でリロード ]");
                    p.playSound(p.getLocation(), Sound.BLOCK_DISPENSER_FAIL, 1.0f, 1.5f);
                    cancelAutoFire(uuid);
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
     * 実際の発砲処理（HitScan 方式）
     */
    private void shoot(Player player, ItemStack gunItem, GunType gunType, GunData data, int ammoCount) {
        // クールダウン設定
        plugin.getCooldownManager().setCooldown(player.getUniqueId(), data.getCooldownTicks());

        // クールダウン完了時のカチッ音フィードバック (特にスナイパー等のボルトアクション風演出)
        if (data.getCooldownTicks() > 10) {
            UUID playerUuid = player.getUniqueId();
            new BukkitRunnable() {
                @Override
                public void run() {
                    Player p = plugin.getServer().getPlayer(playerUuid);
                    if (p != null && p.isOnline() && !plugin.getCooldownManager().isOnCooldown(playerUuid)) {
                        String soundName = plugin.getConfig().getString("effects.cooldown-finish-sound", "BLOCK_LEVER_CLICK");
                        try {
                            p.playSound(p.getLocation(), Sound.valueOf(soundName), 1.0f, 1.3f);
                        } catch (IllegalArgumentException ignored) {}
                    }
                }
            }.runTaskLater(plugin, data.getCooldownTicks());
        }

        // 弾数を減らす
        plugin.getGunItem().setAmmoCount(gunItem, ammoCount - data.getAmmoPerShot());

        // 発砲サウンド再生
        float volume = (float) plugin.getConfig().getDouble("effects.shoot-volume", 1.0);
        float pitch  = (float) plugin.getConfig().getDouble("effects.shoot-pitch", 1.0);
        ParticleUtil.playShootEffect(player, data.getSoundShoot(), data.getParticleShoot(), volume, pitch, plugin.getLogger());

        // 手元右側の銃口位置を取得してマズルフラッシュを表示
        Location muzzleLocation = ParticleUtil.getRightHandMuzzleLocation(player);
        ParticleUtil.playMuzzleFlash(muzzleLocation, plugin.getLogger());

        // 立ち止まり時（地上かつ水平移動速度がほぼゼロ）またはスニーク中の場合はADS扱いにし、動的スプレッドを算出
        boolean isMoving = player.getVelocity().clone().setY(0).lengthSquared() > 0.0001;
        boolean isAds = (player.isOnGround() && !isMoving) || (player.isSneaking() && !plugin.getReloadManager().isReloading(player.getUniqueId(), gunType));
        double finalSpread = plugin.getWeaponSpreadManager().calculateFinalSpread(player, isAds, data);

        // HitScan: ショットガンの場合は極座標サンプリング分散処理へ移譲、それ以外は動的スプレッドを適用してHitScanを実行
        if (gunType == GunType.SHOTGUN) {
            com.example.ultimateguns.physics.ShotgunPolarDispersion.shootShotgun(player, data, muzzleLocation, finalSpread, activeGunDamage);
        } else if (gunType == GunType.RPG7) {
            shootRpgProjectile(player, data, muzzleLocation, finalSpread);
        } else if (gunType == GunType.GRENADE_LAUNCHER) {
            shootGrenadeProjectile(player, data, muzzleLocation, finalSpread);
        } else {
            int pellets = Math.max(1, data.getPellets());
            for (int i = 0; i < pellets; i++) {
                performHitScan(player, data, muzzleLocation, finalSpread);
            }
        }

        // 反動（リコイル）適用: アンチチート安全な物理ノックバックおよびオプションのカメラ視点移動
        if (data.getRecoilPitch() > 0 || data.getRecoilYaw() > 0) {
            // 1. アンチチートに誤検知されない物理ノックバック反動 (デフォルト true)
            // 空中（ジャンプ・落下中）での発砲時は移動がガクガクになる現象（ラバーバンド・アンチチート競合）を防ぐため地上時のみ適用
            if (plugin.getConfig().getBoolean("effects.enable-knockback-recoil", true) && player.isOnGround()) {
                double strength = plugin.getConfig().getDouble("effects.knockback-recoil-strength", 0.08) * (data.getRecoilPitch() / 2.0);
                if (strength > 0) {
                    Vector recoilVec = player.getEyeLocation().getDirection().clone().multiply(-strength);
                    recoilVec.setY(recoilVec.getY() * 0.5); // 上下の過度な跳ね上がりを抑える
                    player.setVelocity(player.getVelocity().add(recoilVec));
                }
            }

            // 2. カメラ視点移動の反動 (アンチチートで誤検知される場合があるためデフォルト false)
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
            // 発砲直後から次の弾の準備完了までのクールダウン期間は、テクスチャを2（custom-model-data-empty: shotgun_2）に差し替える
            if (data.getCustomModelDataEmpty() > 0) {
                ItemMeta meta = gunItem.getItemMeta();
                if (meta != null) {
                    meta.setCustomModelData(data.getCustomModelDataEmpty());
                    gunItem.setItemMeta(meta);
                }
            }

            long cdTicks = data.getCooldownTicks();
            UUID playerUuid = player.getUniqueId();

            // 「ガシャ」という軽めのコッキング音（オープン・クローズ2段階）をクールダウン期間に再生
            long soundOpenTick = Math.max(1, cdTicks / 3);
            long soundCloseTick = Math.max(2, (cdTicks * 2) / 3);

            new BukkitRunnable() {
                @Override
                public void run() {
                    Player p = plugin.getServer().getPlayer(playerUuid);
                    if (p != null && p.isOnline()) {
                        try {
                            p.playSound(p.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_OPEN, 0.7f, 1.4f);
                            p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 0.6f, 1.2f);
                        } catch (Exception ignored) {}
                    }
                }
            }.runTaskLater(plugin, soundOpenTick);

            new BukkitRunnable() {
                @Override
                public void run() {
                    Player p = plugin.getServer().getPlayer(playerUuid);
                    if (p != null && p.isOnline()) {
                        try {
                            p.playSound(p.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 0.7f, 1.3f);
                        } catch (Exception ignored) {}
                    }
                }
            }.runTaskLater(plugin, soundCloseTick);

            // 次の弾の準備完了時（クールダウン完了時）にテクスチャを1（通常モデル）へ戻す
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
                                        if (meta != null && (!meta.hasCustomModelData() || meta.getCustomModelData() != data.getCustomModelData())) {
                                            meta.setCustomModelData(data.getCustomModelData());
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
     * RayTrace による HitScan 判定。
     * 右側の銃口位置からの高視認性弾道を描画し、ヘッドショットや距離減衰判定を行う。
     */
    private void performHitScan(Player player, GunData data, Location muzzleLocation) {
        performHitScan(player, data, muzzleLocation, data.getSpread());
    }

    private void performHitScan(Player player, GunData data, Location muzzleLocation, double spread) {
        Location eyeLocation = player.getEyeLocation();
        Vector direction = eyeLocation.getDirection().clone();

        // スプレッド（拡散）を方向ベクトルに適用
        if (spread > 0) {
            direction.add(new Vector(
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0
            )).normalize();
        }

        // RayTrace 実行（自分自身は除外・流体は無視・ヒットボックスサイズ 0.1）
        RayTraceResult result = player.getWorld().rayTrace(
                eyeLocation,
                direction,
                data.getRange(),
                FluidCollisionMode.NEVER,
                false,
                0.1,
                entity -> entity != player && entity instanceof LivingEntity
        );

        if (result == null) {
            // どこにも当たらなかった場合でも弾道を描画
            Location endLoc = muzzleLocation.clone().add(direction.clone().multiply(data.getRange()));
            ParticleUtil.playBulletTrail(muzzleLocation, endLoc);
            return;
        }

        if (result.getHitEntity() instanceof LivingEntity target) {
            Location hitLocation = result.getHitPosition().toLocation(player.getWorld());

            // 距離減衰ダメージ計算
            double distance = eyeLocation.distance(hitLocation);
            double finalDamage = calculateFalloffDamage(data.getDamage(), distance, data.getRange());

            // ヘッドショット判定（ヒット位置のY座標が、ターゲットの足元から目の高さ75%以上の位置か）
            double hitHeight = hitLocation.getY() - target.getLocation().getY();
            boolean isHeadshot = hitHeight >= target.getEyeHeight() * 0.75;

            if (isHeadshot && data.getHeadshotMultiplier() > 1.0) {
                finalDamage *= data.getHeadshotMultiplier();
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.0f, 1.5f);
                ParticleUtil.playHeadshotEffect(hitLocation);
            } else {
                ParticleUtil.playEntityHitEffect(hitLocation);
            }

            // ダメージ適用（ショットガン散弾やSMG連射がバニラの無敵時間で無効化されないようリセット）
            target.setNoDamageTicks(0);
            target.setKiller(player);

            // 銃射撃としての正確なダメージ適用とインジケーター（RascraftPluginPacks連携）を両立するため、
            // 攻撃元プレイヤーから直接ダメージを適用しつつ、近接殴りキャンセル判定をスキップさせる
            try {
                activeGunDamage.add(player.getUniqueId());
                target.damage(finalDamage, player);
            } finally {
                activeGunDamage.remove(player.getUniqueId());
            }

            target.setNoDamageTicks(0);

            // 弾道描画
            ParticleUtil.playBulletTrail(muzzleLocation, hitLocation);

        } else if (result.getHitBlock() != null) {
            // ブロックヒットエフェクト
            Location blockHit = result.getHitPosition().toLocation(player.getWorld());
            ParticleUtil.playHitEffect(blockHit);
            ParticleUtil.playBulletTrail(muzzleLocation, blockHit);
        }
    }

    private double calculateFalloffDamage(double baseDamage, double distance, double maxRange) {
        if (!plugin.getConfig().getBoolean("damage.falloff-enabled", true)) {
            return baseDamage;
        }
        double falloffRate = plugin.getConfig().getDouble("damage.falloff-rate", 0.5);
        double ratio = Math.min(distance / maxRange, 1.0);
        double damage = baseDamage * (1.0 - ratio * falloffRate);
        return Math.max(damage, 1.0);
    }

    private void shootRpgProjectile(Player player, GunData data, Location muzzleLocation, double spread) {
        Location eyeLocation = player.getEyeLocation();
        Vector direction = eyeLocation.getDirection().clone();

        if (spread > 0) {
            direction.add(new Vector(
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0
            )).normalize();
        }

        double speed = data.getProjectileSpeed();
        Location currentLocation = muzzleLocation.clone();

        new BukkitRunnable() {
            int ticks = 0;
            @Override
            public void run() {
                if (ticks++ > (int)(data.getRange() / speed) || !currentLocation.getChunk().isLoaded()) {
                    this.cancel();
                    return;
                }

                Vector step = direction.clone().multiply(speed);
                RayTraceResult result = player.getWorld().rayTrace(
                        currentLocation, direction, speed, FluidCollisionMode.NEVER, false, 0.2,
                        entity -> entity != player && entity instanceof LivingEntity
                );

                if (result != null) {
                    Location hitLoc = result.getHitPosition().toLocation(player.getWorld());
                    createExplosion(hitLoc, player, data.getDamage());
                    this.cancel();
                    return;
                }

                currentLocation.add(step);
                org.bukkit.Particle.DustOptions dust = new org.bukkit.Particle.DustOptions(org.bukkit.Color.WHITE, 1.5f);
                player.getWorld().spawnParticle(org.bukkit.Particle.DUST, currentLocation, 5, 0.1, 0.1, 0.1, 0.0, dust);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void createExplosion(Location loc, Player player, double damage) {
        loc.getWorld().spawnParticle(org.bukkit.Particle.EXPLOSION_EMITTER, loc, 1);
        loc.getWorld().playSound(loc, org.bukkit.Sound.ENTITY_GENERIC_EXPLODE, 4.0f, 1.0f);
        
        double radius = 4.0;
        for (org.bukkit.entity.Entity entity : loc.getWorld().getNearbyEntities(loc, radius, radius, radius)) {
            if (entity instanceof LivingEntity) {
                LivingEntity target = (LivingEntity) entity;
                double distance = target.getLocation().distance(loc);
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
    }

    private void shootGrenadeProjectile(Player player, GunData data, Location muzzleLocation, double spread) {
        Location eyeLocation = player.getEyeLocation();
        Vector direction = eyeLocation.getDirection().clone();

        if (spread > 0) {
            direction.add(new Vector(
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0
            )).normalize();
        }

        org.bukkit.inventory.ItemStack grenadeBlock = new org.bukkit.inventory.ItemStack(org.bukkit.Material.BLACK_CONCRETE);
        org.bukkit.entity.Item grenadeItem = player.getWorld().dropItem(muzzleLocation, grenadeBlock);
        grenadeItem.setVelocity(direction.multiply(data.getProjectileSpeed() * 2.0));
        grenadeItem.setPickupDelay(Integer.MAX_VALUE);
        grenadeItem.setOwner(player.getUniqueId());

        new BukkitRunnable() {
            int ticks = 0;
            @Override
            public void run() {
                if (grenadeItem.isDead() || ticks++ > 60) {
                    if (!grenadeItem.isDead()) {
                        createExplosion(grenadeItem.getLocation(), player, data.getDamage());
                        grenadeItem.remove();
                    }
                    this.cancel();
                    return;
                }

                boolean hit = false;
                for (org.bukkit.entity.Entity e : grenadeItem.getNearbyEntities(0.6, 0.6, 0.6)) {
                    if (e instanceof LivingEntity) {
                        if (e.equals(player) && ticks < 5) continue;
                        hit = true;
                        break;
                    }
                }

                if (hit) {
                    createExplosion(grenadeItem.getLocation(), player, data.getDamage());
                    grenadeItem.remove();
                    this.cancel();
                } else {
                    player.getWorld().spawnParticle(org.bukkit.Particle.CAMPFIRE_COSY_SMOKE, grenadeItem.getLocation(), 1, 0, 0, 0, 0);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }
}
