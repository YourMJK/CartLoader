package com.mjkrempl.cartloader.Events;

import com.mjkrempl.cartloader.CartLoader;
import com.mjkrempl.cartloader.ChunkManagement.GlobalChunkManager;
import com.mjkrempl.cartloader.Minecart.CustomMinecartEntityCache;
import org.bukkit.Tag;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Vehicle;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.event.vehicle.VehicleCreateEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import javax.annotation.Nullable;
import java.util.Set;
import java.util.Arrays;
import java.util.logging.Level;

public class VehicleUpdateEventListener implements Listener {
	private static final double VANILLA_EMPTY_CONTAINER_DRAG = 0.98;
	private static final double VANILLA_FULL_CONTAINER_DRAG_PENALTY = 0.01;
	private static final double VANILLA_PASSENGER_DRAG = 0.997;
	private static final double MIN_MOVING_SPEED_SQUARED = 0.0025; // speed < 0.05
	
	private final GlobalChunkManager chunkManager;
	private final @Nullable Set<EntityType> entityTypes;
	private final @Nullable CustomMinecartEntityCache entityCache;
	private final double speedThreshold;
	private final int updateInterval;
	private final boolean customMinecartsHavePlayerLikeMomentum;
	
	public VehicleUpdateEventListener(GlobalChunkManager chunkManager, @Nullable Set<EntityType> entityTypes, @Nullable CustomMinecartEntityCache entityCache, double speedThreshold, int updateInterval, boolean customMinecartsHavePlayerLikeMomentum) {
		this.chunkManager = chunkManager;
		this.entityTypes = entityTypes;
		this.entityCache = entityCache;
		this.speedThreshold = speedThreshold;
		this.updateInterval = updateInterval;
		this.customMinecartsHavePlayerLikeMomentum = customMinecartsHavePlayerLikeMomentum;
	}
	
	@EventHandler
	public void onVehicleMove(VehicleMoveEvent event) {
		Vehicle vehicle = event.getVehicle();
		boolean isCustomMinecart = isCustomMinecart(vehicle);
		
		// Ignore non-specified and non-custom vehicles
		if (!isSpecifiedMinecartType(vehicle) && !isCustomMinecart) return;
		
		
		boolean isContainerMinecart = vehicle instanceof Minecart && vehicle instanceof InventoryHolder;
		if (isCustomMinecart && customMinecartsHavePlayerLikeMomentum && isContainerMinecart) {
			applyPlayerLikeMomentum((Minecart) vehicle, (InventoryHolder) vehicle);
		}
		
		
		double speed = vehicle.getVelocity().length();
		int ticks = vehicle.getTicksLived();
		
		// Only update chunks occasionally and only for significantly moving vehicles
		if (speed >= speedThreshold && ticks % updateInterval == 0) {
			CartLoader.log(Level.INFO, "Moving " + vehicle.getUniqueId() + ": " + ticks + " " + Math.round(speed*100)/100.0 + " " + vehicle.getLocation());
			chunkManager.onEntityActivity(vehicle);
		}
	}
	
	@EventHandler
	public void onVehicleCreate(VehicleCreateEvent event) {
		Vehicle vehicle = event.getVehicle();
		if (!isValid(vehicle)) return;
		
		CartLoader.log(Level.INFO, "Created " + vehicle.getUniqueId());
		chunkManager.onEntityCreated(vehicle);
	}
	
	@EventHandler
	public void onVehicleDestroy(VehicleDestroyEvent event) {
		Vehicle vehicle = event.getVehicle();
		
		// Remove vehicle from cache
		if (entityCache != null) {
			entityCache.remove(vehicle);
		}
		
		if (!isValid(vehicle)) return;
		
		CartLoader.log(Level.INFO, "Destroyed " + vehicle.getUniqueId());
		chunkManager.onEntityDestroyed(vehicle);
	}
	
	
	private void applyPlayerLikeMomentum(Minecart minecart, InventoryHolder holder) {
		// Apply only while on rails so derailments or resting carts behave naturally
		if (!Tag.RAILS.isTagged(minecart.getLocation().getBlock().getType())) return;
		
		Vector vel = minecart.getVelocity();
		double horizontalSpeedSq = vel.getX() * vel.getX() + vel.getZ() * vel.getZ();
		// Do not push nearly stopped carts (e.g., stopped by CraftBook [Brake] or unloaded station)
		if (horizontalSpeedSq < MIN_MOVING_SPEED_SQUARED) return;
		
		// Vanilla container drag: 0.98 when empty, down to 0.97 when full; player-occupied cart is 0.997
		ItemStack[] contents = holder.getInventory().getContents();
		long filledSlots = Arrays.stream(contents)
			.filter(item -> item != null && !item.getType().isAir())
			.count();
		
		double fillRatio = contents.length > 0 ? (double) filledSlots / contents.length : 0.0;
		double vanillaDrag = VANILLA_EMPTY_CONTAINER_DRAG - (VANILLA_FULL_CONTAINER_DRAG_PENALTY * fillRatio);
		double compensation = VANILLA_PASSENGER_DRAG / vanillaDrag;
		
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
	
	private boolean isValid(Vehicle vehicle) {
		return isSpecifiedMinecartType(vehicle) || isCustomMinecart(vehicle);
	}
	
	private boolean isSpecifiedMinecartType(Vehicle vehicle) {
		return entityTypes != null && entityTypes.contains(vehicle.getType());
	}
	
	private boolean isCustomMinecart(Vehicle vehicle) {
		return entityCache != null && entityCache.isCustomMinecart(vehicle);
	}
}
