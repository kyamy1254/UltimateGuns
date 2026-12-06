package com.example.ultimateguns.listener;

import com.example.ultimateguns.UltimateGuns;
import com.example.ultimateguns.gun.GunData;
import com.example.ultimateguns.gun.GunType;
import com.example.ultimateguns.physics.ShotgunPolarDispersion;
import com.example.ultimateguns.util.MessageUtil;
import com.example.ultimateguns.util.ParticleUtil;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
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
    private final Set<UUID> activeGunDamage = ConcurrentHashMap.newKeySet();
    private final Set<Item> activeGrenades = ConcurrentHashMap.newKeySet();

    public GunShootListener(UltimateGuns plugin) {
        this.plugin = plugin;
    }

    /**
     * プレイヤー退出時に連射タスクを停止・クリーンアップする
     */
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        cleanupPlayer(event.getPlayer().getUniqueId());
    }

    /**
     * 指定プレイヤーの連射タスクと記録をクリーンアップする
     */
    public void cleanupPlayer(UUID uuid) {
        cancelAutoFire(uuid);
        activeGunDamage.remove(uuid);
    }

    /**
     * プラグイン無効化時に全連射タスクおよび残存グレネードエンティティをクリーンアップする
     */
    public void cleanupAll() {
        for (BukkitTask task : autoFireTasks.values()) {
            if (task != null) {
                task.cancel();
            }
        }
        autoFireTasks.clear();
        lastRightClickTime.clear();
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

        // 右クリックのみ処理
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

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
     * 実際の発砲処理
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
                        Sound finishSound = ParticleUtil.resolveSound(soundName);
                        if (finishSound != null) {
                            p.playSound(p.getLocation(), finishSound, 1.0f, 1.3f);
                        }
                    }
                }
            }.runTaskLater(plugin, data.getCooldownTicks());
        }

        // 弾数を減らす
        plugin.getGunItem().setAmmoCount(gunItem, ammoCount - data.getAmmoPerShot());

        // 発砲サウンド・設定パーティクル再生
        float volume = (float) plugin.getConfig().getDouble("effects.shoot-volume", 1.0);
        float pitch  = (float) plugin.getConfig().getDouble("effects.shoot-pitch", 1.0);
        ParticleUtil.playShootEffect(player, data.getSoundShoot(), data.getParticleShoot(), volume, pitch, plugin.getLogger());

        // 手元右側の銃口位置を取得してマズルフラッシュを表示
        Location muzzleLocation = ParticleUtil.getRightHandMuzzleLocation(player);
        ParticleUtil.playMuzzleFlash(muzzleLocation, plugin.getLogger());

        // 立ち止まり時またはスニーク中の場合はADS扱いにし、動的スプレッドを算出
        boolean isMoving = plugin.getWeaponSpreadManager().isMovingHorizontally(player);
        boolean isAds = (player.isOnGround() && !isMoving) || (player.isSneaking() && !plugin.getReloadManager().isReloading(player.getUniqueId(), gunType));
        double finalSpread = plugin.getWeaponSpreadManager().calculateFinalSpread(player, isAds, data);

        boolean falloffEnabled = plugin.getConfig().getBoolean("damage.falloff-enabled", true);
        double falloffRate = plugin.getConfig().getDouble("damage.falloff-rate", 0.5);

        // 発砲方式の分岐
        if (gunType == GunType.SHOTGUN) {
            ShotgunPolarDispersion.shootShotgun(player, data, muzzleLocation, finalSpread, activeGunDamage, falloffEnabled, falloffRate);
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

        // 反動（リコイル）適用
        if (data.getRecoilPitch() > 0 || data.getRecoilYaw() > 0) {
            // 1. 物理ノックバック反動 (デフォルト false、config.ymlに準拠)
            if (plugin.getConfig().getBoolean("effects.enable-knockback-recoil", false) && player.isOnGround()) {
                double strength = plugin.getConfig().getDouble("effects.knockback-recoil-strength", 0.08) * (data.getRecoilPitch() / 2.0);
                if (strength > 0) {
                    Vector recoilVec = player.getEyeLocation().getDirection().clone().multiply(-strength);
                    recoilVec.setY(recoilVec.getY() * 0.5);
                    player.setVelocity(player.getVelocity().add(recoilVec));
                }
            }

            // 2. カメラ視点移動の反動 (デフォルト false)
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
            UUID playerUuid = player.getUniqueId();

            long soundOpenTick = Math.max(1, cdTicks / 3);
            long soundCloseTick = Math.max(2, (cdTicks * 2) / 3);

            new BukkitRunnable() {
                @Override
                public void run() {
                    Player p = plugin.getServer().getPlayer(playerUuid);
                    if (p != null && p.isOnline()) {
                        p.playSound(p.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_OPEN, 0.7f, 1.4f);
                        p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 0.6f, 1.2f);
                    }
                }
            }.runTaskLater(plugin, soundOpenTick);

            new BukkitRunnable() {
                @Override
                public void run() {
                    Player p = plugin.getServer().getPlayer(playerUuid);
                    if (p != null && p.isOnline()) {
                        p.playSound(p.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 0.7f, 1.3f);
                    }
                }
            }.runTaskLater(plugin, soundCloseTick);

            // 次の弾の準備完了時に通常モデルへ戻す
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
     * 有効な射撃ターゲット（防具立て・死亡済み・発砲者自身を除外）かどうかを判定する
     */
    private boolean isValidLivingTarget(Entity entity, Player shooter) {
        return entity != shooter
                && entity instanceof LivingEntity living
                && !(living instanceof ArmorStand)
                && !living.isDead();
    }

    /**
     * RayTrace による HitScan 判定
     */
    private void performHitScan(Player player, GunData data, Location muzzleLocation, double spread) {
        Location eyeLocation = player.getEyeLocation();
        Vector direction = eyeLocation.getDirection().clone();

        if (spread > 0) {
            direction.add(new Vector(
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0
            )).normalize();
        }

        RayTraceResult result = player.getWorld().rayTrace(
                eyeLocation,
                direction,
                data.getRange(),
                FluidCollisionMode.NEVER,
                false,
                0.1,
                entity -> isValidLivingTarget(entity, player)
        );

        if (result == null) {
            Location endLoc = muzzleLocation.clone().add(direction.clone().multiply(data.getRange()));
            ParticleUtil.playBulletTrail(muzzleLocation, endLoc);
            return;
        }

        if (result.getHitEntity() instanceof LivingEntity target) {
            Location hitLocation = result.getHitPosition().toLocation(player.getWorld());

            double distance = eyeLocation.distance(hitLocation);
            double finalDamage = calculateFalloffDamage(data.getDamage(), distance, data.getRange());

            double hitHeight = hitLocation.getY() - target.getLocation().getY();
            boolean isHeadshot = hitHeight >= target.getEyeHeight() * 0.75;

            if (isHeadshot && data.getHeadshotMultiplier() > 1.0) {
                finalDamage *= data.getHeadshotMultiplier();
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.0f, 1.5f);
                ParticleUtil.playHeadshotEffect(hitLocation);
            } else {
                ParticleUtil.playEntityHitEffect(hitLocation);
            }

            target.setNoDamageTicks(0);
            target.setKiller(player);

            try {
                activeGunDamage.add(player.getUniqueId());
                target.damage(finalDamage, player);
            } finally {
                activeGunDamage.remove(player.getUniqueId());
            }

            target.setNoDamageTicks(0);
            ParticleUtil.playBulletTrail(muzzleLocation, hitLocation);

        } else if (result.getHitBlock() != null) {
            Location blockHit = result.getHitPosition().toLocation(player.getWorld());
            ParticleUtil.playHitEffect(blockHit);
            ParticleUtil.playBulletTrail(muzzleLocation, blockHit);
        }
    }

    private double calculateFalloffDamage(double baseDamage, double distance, double maxRange) {
        boolean falloffEnabled = plugin.getConfig().getBoolean("damage.falloff-enabled", true);
        double falloffRate = plugin.getConfig().getDouble("damage.falloff-rate", 0.5);
        return ShotgunPolarDispersion.calculateFalloffDamage(baseDamage, distance, maxRange, falloffEnabled, falloffRate);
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
                if (ticks++ > (int) (data.getRange() / speed) || !currentLocation.getChunk().isLoaded()) {
                    this.cancel();
                    return;
                }

                Vector step = direction.clone().multiply(speed);
                RayTraceResult result = player.getWorld().rayTrace(
                        currentLocation, direction, speed, FluidCollisionMode.NEVER, false, 0.2,
                        entity -> isValidLivingTarget(entity, player)
                );

                if (result != null) {
                    Location hitLoc = result.getHitPosition().toLocation(player.getWorld());
                    createExplosion(hitLoc, player, data.getDamage());
                    this.cancel();
                    return;
                }

                currentLocation.add(step);
                Particle.DustOptions dust = new Particle.DustOptions(Color.WHITE, 1.5f);
                player.getWorld().spawnParticle(Particle.DUST, currentLocation, 5, 0.1, 0.1, 0.1, 0.0, dust);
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
        Vector direction = eyeLocation.getDirection().clone();

        if (spread > 0) {
            direction.add(new Vector(
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0,
                    (Math.random() - 0.5) * spread * 2.0
            )).normalize();
        }

        ItemStack grenadeBlock = new ItemStack(org.bukkit.Material.BLACK_CONCRETE);
        Item grenadeItem = player.getWorld().dropItem(muzzleLocation, grenadeBlock);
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
                    player.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, grenadeItem.getLocation(), 1, 0, 0, 0, 0);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }
}
