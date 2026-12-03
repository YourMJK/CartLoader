package com.mjkrempl.cartloader.Events;

import com.mjkrempl.cartloader.ChunkManagement.GlobalChunkManager;
import com.mjkrempl.cartloader.Minecart.CustomMinecartEntityCache;
import org.bukkit.Tag;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Vehicle;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import javax.annotation.Nullable;
import java.util.Set;

public class VehicleMoveEventListener implements Listener {
	private final GlobalChunkManager chunkManager;
	private final @Nullable Set<EntityType> entityTypes;
	private final @Nullable CustomMinecartEntityCache entityCache;
	private final double speedThreshold;
	private final int updateInterval;
	private final boolean playerLikePhysics;
	
	public VehicleMoveEventListener(GlobalChunkManager chunkManager, @Nullable Set<EntityType> entityTypes, @Nullable CustomMinecartEntityCache entityCache, double speedThreshold, int updateInterval, boolean playerLikePhysics) {
		this.chunkManager = chunkManager;
		this.entityTypes = entityTypes;
		this.entityCache = entityCache;
		this.speedThreshold = speedThreshold;
		this.updateInterval = updateInterval;
		this.playerLikePhysics = playerLikePhysics;
	}
	
	@EventHandler
	public void onVehicleMove(VehicleMoveEvent event) {
		Vehicle vehicle = event.getVehicle();
		boolean custom = isCustomMinecart(vehicle);
		
		// Ignore non-specified and non-custom vehicles
		if (!isSpecifiedMinecartType(vehicle) && !custom) return;
		
		// Compensate vanilla container minecart drag so custom chunk-loading carts glide like passenger carts
		if (custom && playerLikePhysics && vehicle instanceof Minecart minecart && vehicle instanceof InventoryHolder holder) {
			applyPlayerLikePhysics(minecart, holder);
		}
		
		double speed = vehicle.getVelocity().length();
		int ticks = vehicle.getTicksLived();
		
		// Only update chunks occasionally and only for significantly moving vehicles
		if (speed >= speedThreshold && ticks % updateInterval == 0) {
			chunkManager.onEntityActivity(vehicle);
		}
	}
	
	private void applyPlayerLikePhysics(Minecart minecart, InventoryHolder holder) {
		// Apply only while on rails so derailments or resting carts behave naturally
		if (!Tag.RAILS.isTagged(minecart.getLocation().getBlock().getType())) return;
		
		Vector vel = minecart.getVelocity();
		double horizontalSpeedSq = vel.getX() * vel.getX() + vel.getZ() * vel.getZ();
		// Do not push nearly stopped carts (e.g., stopped by CraftBook [Brake] or unloaded station)
		if (horizontalSpeedSq < 0.0025) return; // speed < 0.05
		
		// Vanilla container drag: 0.98 when empty, down to 0.97 when full; player-occupied cart is 0.997
		ItemStack[] contents = holder.getInventory().getContents();
		int filledSlots = 0;
		for (ItemStack item : contents) {
			if (item != null && !item.getType().isAir()) {
				filledSlots++;
			}
		}
		double fillRatio = contents.length > 0 ? (double) filledSlots / contents.length : 0.0;
		double vanillaDrag = 0.98 - (0.01 * fillRatio);
		double compensation = 0.997 / vanillaDrag;
		
		vel.setX(vel.getX() * compensation);
		vel.setZ(vel.getZ() * compensation);
		
		// Respect CraftBook / server maxSpeed cap so carts never derail on corners
		double maxSpeed = minecart.getMaxSpeed();
		double newSpeed = vel.length();
		if (newSpeed > maxSpeed && newSpeed > 0) {
			vel.multiply(maxSpeed / newSpeed);
		}
		
		minecart.setVelocity(vel);
	}
	
	private boolean isSpecifiedMinecartType(Vehicle vehicle) {
		return entityTypes != null && entityTypes.contains(vehicle.getType());
	}
	
	private boolean isCustomMinecart(Vehicle vehicle) {
		return entityCache != null && entityCache.isCustomMinecart(vehicle);
	}
}
