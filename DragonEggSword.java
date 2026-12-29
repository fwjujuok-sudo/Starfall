package com.dragonsword;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.time.Duration;
import java.util.Arrays;

public final class DragonEggSword extends JavaPlugin implements Listener {

    private static final int GLOW_SECONDS = 30 * 60;

    private NamespacedKey swordKey;
    private NamespacedKey recipeKey;
    private int secondsLeft;
    private BossBar bar;

    @Override
    public void onEnable() {
        swordKey = new NamespacedKey(this, "egg_sword");
        recipeKey = new NamespacedKey(this, "egg_sword_recipe");

        ShapelessRecipe recipe = new ShapelessRecipe(recipeKey, createSword());
        recipe.addIngredient(Material.DRAGON_EGG);
        recipe.addIngredient(Material.NETHERITE_SWORD);
        Bukkit.addRecipe(recipe);

        Bukkit.getPluginManager().registerEvents(this, this);

        // Resume the timer after a restart
        secondsLeft = getConfig().getInt("seconds-left", 0);
        if (secondsLeft > 0) showBar();

        Bukkit.getScheduler().runTaskTimer(this, this::applyEffects, 0L, 10L);
        Bukkit.getScheduler().runTaskTimer(this, this::tickTimer, 20L, 20L);
    }

    @Override
    public void onDisable() {
        saveTimer();
        hideBar();
        Bukkit.removeRecipe(recipeKey);
    }

    // ---------- The sword ----------

    private ItemStack createSword() {
        ItemStack item = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = item.getItemMeta();

        meta.displayName(gradient("<bold>Starfall")
                .decoration(TextDecoration.ITALIC, false));
        meta.setUnbreakable(true);
        meta.addEnchant(Enchantment.SHARPNESS, 6, true);

        // Custom modifiers replace the vanilla ones, so add the normal damage and speed back first
        meta.setAttributeModifiers(Material.NETHERITE_SWORD.getDefaultAttributeModifiers(EquipmentSlot.HAND));
        addReach(meta, Attribute.ENTITY_INTERACTION_RANGE, "entity_reach");
        addReach(meta, Attribute.BLOCK_INTERACTION_RANGE, "block_reach");

        meta.getPersistentDataContainer().set(swordKey, PersistentDataType.BOOLEAN, true);
        item.setItemMeta(meta);
        return item;
    }

    private void addReach(ItemMeta meta, Attribute attribute, String name) {
        meta.addAttributeModifier(attribute, new AttributeModifier(
                new NamespacedKey(this, name), 1.0,
                AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
    }

    private Component gradient(String text) {
        return MiniMessage.miniMessage().deserialize("<gradient:#9D4EDD:#F5EEFF>" + text);
    }

    private boolean isSword(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(swordKey, PersistentDataType.BOOLEAN);
    }

    // ---------- Effects and timer ----------

    private void applyEffects() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (isSword(player.getInventory().getItemInMainHand())) {
                give(player, PotionEffectType.SPEED, 1); // amplifier 1 = Speed II
            }
            // Glow while carried anywhere, so it can't be hidden by switching slots
            if (secondsLeft > 0 && carriesSword(player)) {
                give(player, PotionEffectType.GLOWING, 0);
            }
        }
    }

    private boolean carriesSword(Player player) {
        return isSword(player.getItemOnCursor())
                || Arrays.stream(player.getInventory().getContents()).anyMatch(this::isSword);
    }

    private void give(Player player, PotionEffectType type, int amplifier) {
        player.addPotionEffect(new PotionEffect(type, 30, amplifier, true, false, true));
    }

    private void tickTimer() {
        if (secondsLeft <= 0) return;
        secondsLeft--;
        if (secondsLeft == 0) {
            hideBar();
            saveTimer();
            return;
        }
        updateBar();
        if (secondsLeft % 10 == 0) saveTimer();
    }

    private void showBar() {
        if (bar == null) {
            bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
        }
        updateBar();
        Bukkit.getOnlinePlayers().forEach(p -> p.showBossBar(bar));
    }

    private void updateBar() {
        String time = String.format("%02d:%02d", secondsLeft / 60, secondsLeft % 60);
        bar.name(gradient("Starfall glow: " + time));
        bar.progress(Math.min(1f, secondsLeft / (float) GLOW_SECONDS));
    }

    private void hideBar() {
        if (bar != null) Bukkit.getOnlinePlayers().forEach(p -> p.hideBossBar(bar));
    }

    private void saveTimer() {
        getConfig().set("seconds-left", secondsLeft);
        saveConfig();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        event.getPlayer().discoverRecipe(recipeKey);
        if (secondsLeft > 0 && bar != null) event.getPlayer().showBossBar(bar);
    }

    // ---------- Crafting ----------

    @EventHandler
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        ItemStack result = event.getInventory().getResult();
        if (!isSword(result)) return;

        for (ItemStack ingredient : event.getInventory().getMatrix()) {
            if (ingredient == null || ingredient.getType() != Material.NETHERITE_SWORD) continue;

            // Don't let an existing egg sword be used to make another
            if (isSword(ingredient)) {
                event.getInventory().setResult(null);
                return;
            }
            // Keep the old sword's enchantments
            ingredient.getEnchantments().forEach((enchant, level) -> {
                if (level > result.getEnchantmentLevel(enchant)) result.addUnsafeEnchantment(enchant, level);
            });
        }
        event.getInventory().setResult(result);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (!isSword(event.getInventory().getResult())) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        // Only allow clicks that are sure to complete, so there are no false announcements
        ClickType click = event.getClick();
        boolean normal = (click == ClickType.LEFT || click == ClickType.RIGHT)
                && player.getItemOnCursor().getType().isAir();
        boolean shift = click.isShiftClick() && player.getInventory().firstEmpty() != -1;
        if (!normal && !shift) {
            event.setCancelled(true);
            return;
        }

        secondsLeft = GLOW_SECONDS;
        showBar();
        saveTimer();
        announce(player.getName());
    }

    @EventHandler
    public void onCrafter(CrafterCraftEvent event) {
        // Stops the Crafter block from making it without a player
        if (isSword(event.getResult())) event.setCancelled(true);
    }

    private void announce(String name) {
        Title title = Title.title(
                gradient("<bold>STARFALL FORGED"),
                gradient("by " + name),
                Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(5), Duration.ofSeconds(1)));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showTitle(title);
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 1f);
        }
    }

    // ---------- Protect Sharpness VI ----------

    @EventHandler
    public void onAnvil(PrepareAnvilEvent event) {
        ItemStack result = event.getResult();
        // Combining with a Sharpness book would otherwise drop it to V
        if (!isSword(event.getInventory().getItem(0)) || !isSword(result)) return;
        if (result.getEnchantmentLevel(Enchantment.SHARPNESS) < 6) {
            result.addUnsafeEnchantment(Enchantment.SHARPNESS, 6);
            event.setResult(result);
        }
    }

    @EventHandler
    public void onGrindstone(PrepareGrindstoneEvent event) {
        if (isSword(event.getInventory().getItem(0)) || isSword(event.getInventory().getItem(1))) {
            event.setResult(null);
        }
    }
}
