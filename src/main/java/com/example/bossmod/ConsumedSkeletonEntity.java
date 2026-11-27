package com.example.yourmod.entity; // <-- cambia al paquete de tu mod

import java.util.EnumSet;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.World;

/**
 * Esqueleto consumido:
 *  - A distancia: ballesta, flechas casi sin dispersion con Wither II.
 *  - Si el objetivo se acerca (< 4 bloques): saca un hacha, ataque fuerte + Wither II.
 *  - Vuelve a la ballesta cuando el objetivo se aleja (> 6 bloques).
 */
public class ConsumedSkeletonEntity extends AbstractSkeletonEntity {

    // ---- Ajustes (cambia a tu gusto) ----
    private static final int WITHER_AMPLIFIER = 1;          // 1 = Wither II (0.5 corazon por segundo)
    private static final int WITHER_TICKS = 300;            // 15 s (vanilla = 200)
    private static final double MELEE_ENTER_SQ = 4.0 * 4.0; // distancia para sacar el hacha
    private static final double MELEE_EXIT_SQ = 6.0 * 6.0;  // distancia para volver a la ballesta
    private static final int SWAP_COOLDOWN = 30;            // ticks minimos entre cambios de arma
    private static final int SHOT_INTERVAL = 40;            // ticks entre disparos
    private static final float ARROW_SPEED = 3.0F;          // velocidad de la flecha (ballesta ~3.15)

    private boolean meleeMode = false;
    private int swapCooldown = 0;

    public ConsumedSkeletonEntity(EntityType<? extends AbstractSkeletonEntity> type, World world) {
        super(type, world);
        // Los goals se crean aqui (despues del super) porque usan campos de esta clase.
        this.goalSelector.add(4, new CrossbowShootGoal(this));
        this.goalSelector.add(4, new ModeMeleeGoal(this, 1.2, false));
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return AbstractSkeletonEntity.createAbstractSkeletonAttributes()
                // Necesario para el melee. El hacha de hierro suma su propio dano encima de este valor.
                .add(EntityAttributes.ATTACK_DAMAGE, 5.0);
    }

    // El constructor de AbstractSkeletonEntity llama a esto para elegir arco/melee segun el item.
    // Lo anulamos porque nosotros gestionamos los goals con meleeMode.
    @Override
    public void updateAttackType() {
    }

    @Override
    protected void initEquipment(Random random, LocalDifficulty localDifficulty) {
        this.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
    }

    @Override
    public void tick() {
        super.tick();
        if (this.getWorld().isClient) return;

        if (swapCooldown > 0) swapCooldown--;

        LivingEntity target = this.getTarget();
        if (target == null || !target.isAlive()) {
            if (meleeMode) setMeleeMode(false);
            return;
        }
        if (swapCooldown > 0) return;

        double distSq = this.squaredDistanceTo(target);
        if (!meleeMode && distSq < MELEE_ENTER_SQ) {
            setMeleeMode(true);
        } else if (meleeMode && distSq > MELEE_EXIT_SQ) {
            setMeleeMode(false);
        }
    }

    private void setMeleeMode(boolean melee) {
        this.meleeMode = melee;
        this.swapCooldown = SWAP_COOLDOWN;
        this.equipStack(EquipmentSlot.MAINHAND, new ItemStack(melee ? Items.IRON_AXE : Items.CROSSBOW));
        this.getNavigation().stop();
        this.playSound(SoundEvents.ENTITY_ITEM_PICKUP, 1.0F, 0.8F);
    }

    // ---- Disparo a distancia ----
    @Override
    public void shootAt(LivingEntity target, float pullProgress) {
        if (!(this.getWorld() instanceof ServerWorld serverWorld)) return;

        ArrowEntity arrow = new ArrowEntity(serverWorld, this, new ItemStack(Items.ARROW), this.getMainHandStack());
        arrow.addEffect(new StatusEffectInstance(StatusEffects.WITHER, WITHER_TICKS, WITHER_AMPLIFIER));

        double dx = target.getX() - this.getX();
        double dy = target.getBodyY(0.3333333333333333) - arrow.getY();
        double dz = target.getZ() - this.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);

        // Dispersion 0 = no falla (la ballesta es precisa).
        arrow.setVelocity(dx, dy + horizontal * 0.08, dz, ARROW_SPEED, 0.0F);

        this.playSound(SoundEvents.ITEM_CROSSBOW_SHOOT, 1.0F, 1.0F / (this.getRandom().nextFloat() * 0.4F + 0.8F));
        serverWorld.spawnEntity(arrow);
    }

    // ---- Melee con Wither ----
    @Override
    public boolean tryAttack(ServerWorld world, Entity target) {
        if (!super.tryAttack(world, target)) return false;
        if (target instanceof LivingEntity living) {
            living.addStatusEffect(new StatusEffectInstance(StatusEffects.WITHER, WITHER_TICKS, WITHER_AMPLIFIER), this);
        }
        return true;
    }

    // ---- Sonidos ----
    @Override
    protected SoundEvent getStepSound() {
        return SoundEvents.ENTITY_SKELETON_STEP;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.ENTITY_SKELETON_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(net.minecraft.entity.damage.DamageSource source) {
        return SoundEvents.ENTITY_SKELETON_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_SKELETON_DEATH;
    }

    // ---- Goals ----
    /** Disparo con ballesta: se acerca si esta lejos, dispara cuando lo ve. Solo activo fuera del modo melee. */
    static class CrossbowShootGoal extends Goal {
        private final ConsumedSkeletonEntity mob;
        private int cooldown = 20;

        CrossbowShootGoal(ConsumedSkeletonEntity mob) {
            this.mob = mob;
            this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
        }

        @Override
        public boolean canStart() {
            LivingEntity t = mob.getTarget();
            return !mob.meleeMode && t != null && t.isAlive();
        }

        @Override
        public boolean shouldContinue() {
            return canStart();
        }

        @Override
        public boolean shouldRunEveryTick() {
            return true;
        }

        @Override
        public void start() {
            mob.setAttacking(true);
        }

        @Override
        public void stop() {
            mob.setAttacking(false);
            mob.getNavigation().stop();
        }

        @Override
        public void tick() {
            LivingEntity t = mob.getTarget();
            if (t == null) return;

            boolean canSee = mob.getVisibilityCache().canSee(t);
            double distSq = mob.squaredDistanceTo(t);
            mob.getLookControl().lookAt(t, 30.0F, 30.0F);

            if (!canSee || distSq > 18.0 * 18.0) {
                mob.getNavigation().startMovingTo(t, 1.0);
            } else {
                mob.getNavigation().stop();
            }

            if (--cooldown <= 0 && canSee) {
                mob.shootAt(t, 1.0F);
                cooldown = SHOT_INTERVAL;
            }
        }
    }

    /** Melee solo cuando meleeMode esta activo. */
    static class ModeMeleeGoal extends MeleeAttackGoal {
        private final ConsumedSkeletonEntity skeleton;

        ModeMeleeGoal(ConsumedSkeletonEntity mob, double speed, boolean pauseWhenMobIdle) {
            super(mob, speed, pauseWhenMobIdle);
            this.skeleton = mob;
        }

        @Override
        public boolean canStart() {
            return skeleton.meleeMode && super.canStart();
        }

        @Override
        public boolean shouldContinue() {
            return skeleton.meleeMode && super.shouldContinue();
        }
    }
}
