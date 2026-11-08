package com.kh.tbrr.data.models;

public class CombatConditionModifiers {
    private int accuracyBonus;
    private int avoidanceBonus;
    private int damageReduction;
    private double damageMultiplier;
    private boolean preventMovement;
    private boolean preventAction;
    private int dotDamage; // 継続ダメージ（フレーバー的に毒や火傷となるすべての「毎ターンダメージ」要因は単一フィールドで管理）

    public CombatConditionModifiers() {
        this.damageMultiplier = 1.0;
    }

    public int getAccuracyBonus() {
        return accuracyBonus;
    }

    public void setAccuracyBonus(int accuracyBonus) {
        this.accuracyBonus = accuracyBonus;
    }

    public int getAvoidanceBonus() {
        return avoidanceBonus;
    }

    public void setAvoidanceBonus(int avoidanceBonus) {
        this.avoidanceBonus = avoidanceBonus;
    }

    public int getDamageReduction() {
        return damageReduction;
    }

    public void setDamageReduction(int damageReduction) {
        this.damageReduction = damageReduction;
    }

    public double getDamageMultiplier() {
        return damageMultiplier;
    }

    public void setDamageMultiplier(double damageMultiplier) {
        this.damageMultiplier = damageMultiplier;
    }

    public boolean isPreventMovement() {
        return preventMovement;
    }

    public void setPreventMovement(boolean preventMovement) {
        this.preventMovement = preventMovement;
    }

    public boolean isPreventAction() {
        return preventAction;
    }

    public void setPreventAction(boolean preventAction) {
        this.preventAction = preventAction;
    }

    public int getDotDamage() {
        return dotDamage;
    }

    public void setDotDamage(int dotDamage) {
        this.dotDamage = dotDamage;
    }

    private int hindranceChance; // 阻害確率デフォルト値（%）。intensity が 0 の場合のフォールバック。

    public int getHindranceChance() {
        return hindranceChance;
    }

    public void setHindranceChance(int hindranceChance) {
        this.hindranceChance = hindranceChance;
    }

    private ScalingData initiativeScaling;

    public ScalingData getInitiativeScaling() {
        return initiativeScaling;
    }

    public void setInitiativeScaling(ScalingData initiativeScaling) {
        this.initiativeScaling = initiativeScaling;
    }

    private double accuracyIntensityScale; // 強度1あたりの命中補正倍率
    private double avoidanceIntensityScale; // 強度1あたりの回避補正倍率
    private boolean damageDealtPercentUp; // 与ダメージを intensity % 増加させるか（増強用）
    private int damageTakenCutPercent; // 被ダメージ割合カット有効化フラグ兼基準値（鉄壁用）
    private java.util.Map<String, Integer> statBonuses; // 基礎ステータス一時補正符号マップ（+1/-1等 × intensity）
    private boolean wakeOnDamage; // 直接攻撃の実ダメージ（SPまたはHPダメージ1以上）で解除されるか（睡眠用）
    private java.util.List<String> disabledTags; // 発動を禁止するアビリティタグ（沈黙用）
    private int hpRegen; // ターン終了時のHP再生有効化フラグ兼基準値
    private int spRegen; // ターン終了時のSP再生有効化フラグ兼基準値

    public double getAccuracyIntensityScale() {
        return accuracyIntensityScale;
    }

    public void setAccuracyIntensityScale(double accuracyIntensityScale) {
        this.accuracyIntensityScale = accuracyIntensityScale;
    }

    public double getAvoidanceIntensityScale() {
        return avoidanceIntensityScale;
    }

    public void setAvoidanceIntensityScale(double avoidanceIntensityScale) {
        this.avoidanceIntensityScale = avoidanceIntensityScale;
    }

    public boolean isDamageDealtPercentUp() {
        return damageDealtPercentUp;
    }

    public void setDamageDealtPercentUp(boolean damageDealtPercentUp) {
        this.damageDealtPercentUp = damageDealtPercentUp;
    }

    public int getDamageTakenCutPercent() {
        return damageTakenCutPercent;
    }

    public void setDamageTakenCutPercent(int damageTakenCutPercent) {
        this.damageTakenCutPercent = damageTakenCutPercent;
    }

    public java.util.Map<String, Integer> getStatBonuses() {
        return statBonuses;
    }

    public void setStatBonuses(java.util.Map<String, Integer> statBonuses) {
        this.statBonuses = statBonuses;
    }

    public boolean isWakeOnDamage() {
        return wakeOnDamage;
    }

    public void setWakeOnDamage(boolean wakeOnDamage) {
        this.wakeOnDamage = wakeOnDamage;
    }

    public java.util.List<String> getDisabledTags() {
        return disabledTags;
    }

    public void setDisabledTags(java.util.List<String> disabledTags) {
        this.disabledTags = disabledTags;
    }

    public int getHpRegen() {
        return hpRegen;
    }

    public void setHpRegen(int hpRegen) {
        this.hpRegen = hpRegen;
    }

    public int getSpRegen() {
        return spRegen;
    }

    public void setSpRegen(int spRegen) {
        this.spRegen = spRegen;
    }
}
