package com.kh.tbrr.data.models;

import java.util.ArrayList;
import java.util.List;

/**
 * アイテムデータモデル
 */
public class Item {
	private String id;
	private String name;
	private String rarity; // common, magic, unique, job
	private String description;
	private List<String> grantedSkills; // このアイテムが付与する技能
	private List<String> grantedTraits; // このアイテムを装備中に得られる特徴/Trait（特徴IDのリスト）
	private List<String> tags; // 武器種などのタグ
	private boolean consumable; // 消費アイテムか
	private boolean losableRandom; // ランダム喪失の対象か（デフォルト: true）
	private int attackBonus; // 攻撃力ボーナス
	private java.util.Map<String, Integer> combatStats; // 戦闘ステータス（might, finesse, insight, presence, sensuality）

	// --- 装備用データ ---
	private String equipmentCategory; // "WEAPON", "ACCESSORY" 等
	private String damageDice;        // "1d8" 等
	private int damageReduction;      // ダメージ軽減値
	private String rangeType;         // 射程タイプ: "melee" / "ranged" / "magic"
	private java.util.Map<String, String> rangeOverride; // 距離→結果の個別上書きマップ（任意。槍など）
	private String weaponAtkStat;     // 通常攻撃時の命中計算ステータス（任意）
	private String weaponScalingStat; // 通常攻撃時のダメージ計算ステータス（任意）
	private Double weaponStatScaling; // 通常攻撃時のダメージ倍率（任意）
	private java.util.Map<String, CombatConditionModifiers> combatConditionModifiers; // 相手のCombatConditionに対する特効補正
	private List<ConditionApplication> applyCombatConditions; // 武器の攻撃命中時に付与する戦闘状態（任意）

	// コンストラクタ
	public Item() {
		this.grantedSkills = new ArrayList<>();
		this.grantedTraits = new ArrayList<>();
		this.tags = new ArrayList<>();
		this.consumable = false;
		this.losableRandom = true;
		this.attackBonus = 0;
		this.combatStats = new java.util.HashMap<>();
		this.damageReduction = 0;
	}

	// Getters and Setters
	public String getId() {
		return id;
	}

	public void setId(String id) {
		this.id = id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getRarity() {
		return rarity;
	}

	public void setRarity(String rarity) {
		this.rarity = rarity;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public List<String> getGrantedSkills() {
		return grantedSkills;
	}

	public void setGrantedSkills(List<String> grantedSkills) {
		this.grantedSkills = grantedSkills;
	}

	public List<String> getGrantedTraits() {
		return grantedTraits;
	}

	public void setGrantedTraits(List<String> grantedTraits) {
		this.grantedTraits = grantedTraits;
	}

	public List<String> getTags() {
		return tags;
	}

	public void setTags(List<String> tags) {
		this.tags = tags;
	}

	public boolean isConsumable() {
		return consumable;
	}

	public void setConsumable(boolean consumable) {
		this.consumable = consumable;
	}

	public int getAttackBonus() {
		return attackBonus;
	}

	public boolean isLosableRandom() {
		return losableRandom;
	}

	public void setLosableRandom(boolean losableRandom) {
		this.losableRandom = losableRandom;
	}

	public void setAttackBonus(int attackBonus) {
		this.attackBonus = attackBonus;
	}

	@Override
	public String toString() {
		return name + " (" + rarity + ")";
	}

	// 戦闘ステータス関連
	public java.util.Map<String, Integer> getCombatStats() {
		return combatStats;
	}

	public void setCombatStats(java.util.Map<String, Integer> combatStats) {
		this.combatStats = combatStats;
	}

	public int getCombatStat(String statName) {
		return combatStats != null ? combatStats.getOrDefault(statName, 0) : 0;
	}

	// --- 装備用ゲッター・セッター ---
	public String getEquipmentCategory() {
		return equipmentCategory;
	}

	public void setEquipmentCategory(String equipmentCategory) {
		this.equipmentCategory = equipmentCategory;
	}

	public String getDamageDice() {
		return damageDice;
	}

	public void setDamageDice(String damageDice) {
		this.damageDice = damageDice;
	}

	public int getDamageReduction() {
		return damageReduction;
	}

	public void setDamageReduction(int damageReduction) {
		this.damageReduction = damageReduction;
	}

	public String getRangeType() {
		return rangeType;
	}

	public void setRangeType(String rangeType) {
		this.rangeType = rangeType;
	}

	public java.util.Map<String, String> getRangeOverride() {
		return rangeOverride;
	}

	public void setRangeOverride(java.util.Map<String, String> rangeOverride) {
		this.rangeOverride = rangeOverride;
	}

	public java.util.Map<String, CombatConditionModifiers> getCombatConditionModifiers() {
		return combatConditionModifiers;
	}

	public void setCombatConditionModifiers(java.util.Map<String, CombatConditionModifiers> combatConditionModifiers) {
		this.combatConditionModifiers = combatConditionModifiers;
	}

	public String getWeaponAtkStat() {
		return weaponAtkStat;
	}

	public void setWeaponAtkStat(String weaponAtkStat) {
		this.weaponAtkStat = weaponAtkStat;
	}

	public String getWeaponScalingStat() {
		return weaponScalingStat;
	}

	public void setWeaponScalingStat(String weaponScalingStat) {
		this.weaponScalingStat = weaponScalingStat;
	}

	public Double getWeaponStatScaling() {
		return weaponStatScaling;
	}

	public void setWeaponStatScaling(Double weaponStatScaling) {
		this.weaponStatScaling = weaponStatScaling;
	}

	public List<ConditionApplication> getApplyCombatConditions() {
		return applyCombatConditions;
	}

	public void setApplyCombatConditions(List<ConditionApplication> applyCombatConditions) {
		this.applyCombatConditions = applyCombatConditions;
	}
}