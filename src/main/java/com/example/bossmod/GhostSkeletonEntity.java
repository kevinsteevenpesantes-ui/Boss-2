package com.example.bossmod.entity; // <-- cambia al paquete de tu mod

import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.EnumSet;

/**
 * Esqueleto fantasma:
 *  - atraviesa paredes (noClip, igual que el Vex)
 *  - persigue a jugadores aunque haya bloques de por medio
 *  - golpe cuerpo a cuerpo: 2 corazones (4.0 de daño)
 *  - cada golpe aplica Levitación 0.5 s (10 ticks)
 */
public class GhostSkeletonEntity extends HostileEntity {

    private static final int LEVITATION_TICKS = 10; // 0.5 segundos
    private static final int ATTACK_COOLDOWN = 20;  // 1 golpe por segundo

    public GhostSkeletonEntity(EntityType<? extends GhostSkeletonEntity> type, World world) {
        super(type, world);
        this.setNoGravity(true);
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.MAX_HEALTH, 20.0)
                .add(EntityAttributes.MOVEMENT_SPEED, 0.25)
                .add(EntityAttributes.ATTACK_DAMAGE, 4.0)   // 4.0 = 2 corazones
                .add(EntityAttributes.FOLLOW_RANGE, 64.0);
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(1, new GhostChaseAndHitGoal(this));
        // checkVisibility = false -> te detecta a través de las paredes
        this.targetSelector.add(1, new ActiveTargetGoal<>(this, PlayerEntity.class, false));
    }

    @Override
    public void tick() {
        this.noClip = true;   // atraviesa bloques mientras se mueve
        super.tick();
        this.noClip = false;  // mismo truco que el Vex
        this.setNoGravity(true);
    }

    @Override
    public boolean isInvulnerableTo(ServerWorld world, DamageSource source) {
        // sin daño por asfixia dentro de bloques
        return super.isInvulnerableTo(world, source)
                || source.isOf(net.minecraft.entity.damage.DamageTypes.IN_WALL);
    }

    // ------------------------------------------------------------------

    static class GhostChaseAndHitGoal extends Goal {
        private final GhostSkeletonEntity ghost;
        private int cooldown;

        GhostChaseAndHitGoal(GhostSkeletonEntity ghost) {
            this.ghost = ghost;
            this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
        }

        @Override
        public boolean canStart() {
            LivingEntity t = ghost.getTarget();
            return t != null && t.isAlive();
        }

        @Override
        public boolean shouldContinue() {
            return canStart();
        }

        @Override
        public void tick() {
            LivingEntity target = ghost.getTarget();
            if (target == null) return;

            ghost.getLookControl().lookAt(target, 30.0F, 30.0F);

            // Vuela en línea recta hacia el jugador, ignorando bloques
            Vec3d dir = new Vec3d(
                    target.getX() - ghost.getX(),
                    target.getBodyY(0.5) - ghost.getBodyY(0.5),
                    target.getZ() - ghost.getZ());

            if (dir.length() > 1.4) {
                ghost.setVelocity(dir.normalize().multiply(0.18));
            } else {
                ghost.setVelocity(Vec3d.ZERO);
            }
            ghost.velocityDirty = true;

            if (cooldown > 0) cooldown--;

            boolean close = ghost.getBoundingBox().expand(0.8, 0.5, 0.8).intersects(target.getBoundingBox());
            if (close && cooldown == 0 && ghost.getWorld() instanceof ServerWorld serverWorld) {
                ghost.swingHand(Hand.MAIN_HAND);
                boolean hit = ghost.tryAttack(serverWorld, target); // usa ATTACK_DAMAGE (2 corazones)
                if (hit) {
                    target.addStatusEffect(new StatusEffectInstance(
                            StatusEffects.LEVITATION, LEVITATION_TICKS, 0, false, false, true), ghost);
                }
                cooldown = ATTACK_COOLDOWN;
            }
        }
    }
}
