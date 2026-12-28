package mimic;

import de.maxhenkel.voicechat.api.audiochannel.AudioPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.Optional;
import java.util.UUID;

public class MimicEntity extends Monster {
    boolean busy;                  // waiting for the AI
    long lastSpoke = System.currentTimeMillis();
    AudioPlayer voice;

    private static final EntityDataAccessor<Optional<UUID>> TARGET =
            SynchedEntityData.defineId(MimicEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Boolean> DISGUISED =
            SynchedEntityData.defineId(MimicEntity.class, EntityDataSerializers.BOOLEAN);

    public MimicEntity(EntityType<? extends Monster> type, Level level) { super(type, level); }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 40)
                .add(Attributes.MOVEMENT_SPEED, 0.23)
                .add(Attributes.ATTACK_DAMAGE, 4)
                .add(Attributes.FOLLOW_RANGE, 40);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(TARGET, Optional.empty());
        entityData.define(DISGUISED, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        // It only attacks in the dark, so you get time to talk to it first
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, false) {
            @Override public boolean canUse() { return level().getMaxLocalRawBrightness(blockPosition()) < 8 && tickCount > 600 && super.canUse(); }
        });
        // Walks up to players like a friend would
        goalSelector.addGoal(3, new Goal() {
            private Player friend;
            { setFlags(java.util.EnumSet.of(Goal.Flag.MOVE)); }
            @Override public boolean canUse() {
                friend = level().getNearestPlayer(MimicEntity.this, 32);
                return friend != null && distanceToSqr(friend) > 25;
            }
            @Override public boolean canContinueToUse() { return friend.isAlive() && distanceToSqr(friend) > 9; }
            @Override public void tick() {
                getLookControl().setLookAt(friend);
                if (tickCount % 10 == 0) getNavigation().moveTo(friend, 1.0);
            }
            @Override public void stop() { getNavigation().stop(); }
        });
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 32));
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    public UUID getTargetPlayer() { return entityData.get(TARGET).orElse(null); }
    public void setTargetPlayer(UUID id) { entityData.set(TARGET, Optional.ofNullable(id)); }
    public boolean isDisguised() { return entityData.get(DISGUISED); }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide || !isAlive()) return;

        if (getTargetPlayer() == null) {   // natural spawn: copy a random player
            var players = getServer().getPlayerList().getPlayers();
            if (!players.isEmpty()) setTargetPlayer(players.get(random.nextInt(players.size())).getUUID());
            return;
        }
        Player near = level().getNearestPlayer(this, 24);
        if (near == null) return;
        double dist = distanceTo(near);
        if (!isDisguised() && dist < 14) {
            entityData.set(DISGUISED, true);
            ((ServerLevel) level()).sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 60, 0.3, 0.8, 0.3, 0.02);
            playSound(SoundEvents.ENDERMAN_STARE, 1.0f, 0.6f);
        }
        VoiceMemory.idle(this);
        if (dist < 10 && tickCount % 60 == 0) playSound(SoundEvents.WARDEN_HEARTBEAT, 1.0f, 1.0f);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (getTargetPlayer() != null) tag.putUUID("MimicTarget", getTargetPlayer());
        tag.putBoolean("Disguised", isDisguised());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("MimicTarget")) setTargetPlayer(tag.getUUID("MimicTarget"));
        entityData.set(DISGUISED, tag.getBoolean("Disguised"));
    }
}
