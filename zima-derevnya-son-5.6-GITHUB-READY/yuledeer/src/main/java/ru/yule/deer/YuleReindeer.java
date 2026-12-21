package ru.yule.deer;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

public class YuleReindeer extends TamableAnimal implements GeoEntity, PlayerRideableJumping {
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
    private static final RawAnimation RUN = RawAnimation.begin().thenLoop("run");
    private static final RawAnimation GRAZE = RawAnimation.begin().thenPlay("graze");
    private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("attack");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final SimpleContainer sack = new SimpleContainer(27);
    private int giftTimer = 6000;
    private float jumpPower;

    public YuleReindeer(EntityType<? extends YuleReindeer> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 40.0)
                .add(Attributes.MOVEMENT_SPEED, 0.26)
                .add(Attributes.ATTACK_DAMAGE, 6.0)
                .add(Attributes.FOLLOW_RANGE, 24.0)
                .add(Attributes.STEP_HEIGHT, 1.1);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.4, true));
        goalSelector.addGoal(2, new BreedGoal(this, 1.0));
        goalSelector.addGoal(3, new TemptGoal(this, 1.1, Ingredient.of(Items.COOKIE), false));
        goalSelector.addGoal(4, new FollowOwnerGoal(this, 1.2, 10.0F, 4.0F));
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 1.0));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new OwnerHurtByTargetGoal(this));
        targetSelector.addGoal(2, new OwnerHurtTargetGoal(this));
        targetSelector.addGoal(3, new HurtByTargetGoal(this));
    }

    // ---------- взаимодействие ----------
    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        if (!isTame() && stack.is(Items.COOKIE)) {
            if (!level().isClientSide) {
                stack.consume(1, player);
                if (random.nextInt(3) == 0) {
                    tame(player);
                    setTarget(null);
                    level().broadcastEntityEvent(this, (byte) 7); // сердечки
                } else {
                    level().broadcastEntityEvent(this, (byte) 6); // дым
                }
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }

        if (isTame() && isOwnedBy(player)) {
            if (isFood(stack)) {
                if (getHealth() < getMaxHealth()) {
                    if (!level().isClientSide) {
                        stack.consume(1, player);
                        heal(6.0F);
                    }
                    return InteractionResult.sidedSuccess(level().isClientSide);
                }
                return super.mobInteract(player, hand); // размножение
            }
            if (player.isSecondaryUseActive()) {
                if (!level().isClientSide) {
                    player.openMenu(new SimpleMenuProvider(
                            (id, inventory, p) -> ChestMenu.threeRows(id, inventory, sack),
                            Component.translatable("container.yuledeer.sack")));
                }
                return InteractionResult.sidedSuccess(level().isClientSide);
            }
            if (!isVehicle() && !isBaby()) {
                if (!level().isClientSide) player.startRiding(this);
                return InteractionResult.sidedSuccess(level().isClientSide);
            }
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public boolean isFood(ItemStack stack) {
        return stack.is(Items.COOKIE);
    }

    @Override
    public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) {
        return YuleDeer.REINDEER.get().create(level);
    }

    // ---------- верховая езда ----------
    @Override
    public LivingEntity getControllingPassenger() {
        if (getFirstPassenger() instanceof Player player && isOwnedBy(player)) return player;
        return super.getControllingPassenger();
    }

    @Override
    protected void tickRidden(Player player, Vec3 input) {
        super.tickRidden(player, input);
        setRot(player.getYRot(), player.getXRot() * 0.5F);
        yRotO = yBodyRot = yHeadRot = getYRot();

        if (isControlledByLocalInstance()) {
            if (onGround() && jumpPower > 0.0F) {
                Vec3 v = getDeltaMovement();
                setDeltaMovement(v.x, 1.0 * jumpPower, v.z);
                hasImpulse = true;
            }
            if (onGround()) jumpPower = 0.0F;
            // волшебное планирование: падает медленно
            Vec3 v = getDeltaMovement();
            if (!onGround() && v.y < -0.15) setDeltaMovement(v.x, -0.15, v.z);
        }
    }

    @Override
    protected Vec3 getRiddenInput(Player player, Vec3 input) {
        float forward = player.zza;
        if (forward < 0.0F) forward *= 0.3F;
        return new Vec3(player.xxa * 0.5F, 0.0, forward);
    }

    @Override
    protected float getRiddenSpeed(Player player) {
        float speed = (float) getAttributeValue(Attributes.MOVEMENT_SPEED);
        return player.isSprinting() ? speed * 1.6F : speed * 1.1F;
    }

    @Override
    public void onPlayerJump(int power) {
        jumpPower = power >= 90 ? 1.0F : 0.4F + 0.4F * power / 90.0F;
    }

    @Override
    public boolean canJump() {
        return isTame();
    }

    @Override
    public void handleStartJump(int power) {
        playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.5F, 1.2F);
    }

    @Override
    public void handleStopJump() {
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    // ---------- бой ----------
    @Override
    public boolean doHurtTarget(Entity target) {
        boolean hit = super.doHurtTarget(target);
        if (hit) {
            triggerAnim("action", "attack");
            if (target instanceof LivingEntity living) {
                living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 1), this);
                living.setTicksFrozen(living.getTicksRequiredToFreeze() + 60);
            }
        }
        return hit;
    }

    // ---------- тик ----------
    @Override
    public void aiStep() {
        super.aiStep();
        boolean moving = getDeltaMovement().horizontalDistanceSqr() > 0.002;
        if (level().isClientSide) {
            if (moving || random.nextInt(12) == 0) {
                level().addParticle(ParticleTypes.SNOWFLAKE,
                        getRandomX(0.7), getY() + random.nextDouble() * 0.4, getRandomZ(0.7), 0.0, 0.02, 0.0);
            }
            return;
        }
        if (isVehicle() && moving && tickCount % 8 == 0) {
            playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.5F, 1.6F);
        }
        if (isTame() && !isBaby() && --giftTimer <= 0) {
            giftTimer = 6000 + random.nextInt(6000); // 5-10 минут
            spawnAtLocation(YuleDeer.GIFT.get());
            playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 2.0F, 0.8F);
        }
        if (!isVehicle() && !moving && getTarget() == null && random.nextInt(400) == 0) {
            getNavigation().stop();
            triggerAnim("action", "graze");
        }
    }

    // ---------- сохранение ----------
    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("Sack", sack.createTag(registryAccess()));
        tag.putInt("GiftTimer", giftTimer);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        sack.fromTag(tag.getList("Sack", Tag.TAG_COMPOUND), registryAccess());
        if (tag.contains("GiftTimer")) giftTimer = tag.getInt("GiftTimer");
    }

    @Override
    protected void dropEquipment() {
        super.dropEquipment();
        Containers.dropContents(level(), this, sack);
    }

    // ---------- звуки ----------
    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.GOAT_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.HORSE_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.HORSE_DEATH;
    }

    // ---------- анимации ----------
    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "move", 5, state -> {
            if (!state.isMoving()) return state.setAndContinue(IDLE);
            return state.setAndContinue(isVehicle() || isAggressive() ? RUN : WALK);
        }));
        controllers.add(new AnimationController<>(this, "action", 3, state -> PlayState.STOP)
                .triggerableAnim("attack", ATTACK)
                .triggerableAnim("graze", GRAZE));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
