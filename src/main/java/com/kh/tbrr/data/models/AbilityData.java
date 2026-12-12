package com.kh.tbrr.data.models;

import java.util.List;
import java.util.Map;

public class AbilityData {
    private String id;
    private String name;
    /** 射程テーブルの参照キー（melee/ranged/projectile/sweep/spear）。
     *  null の場合は武器の rangeType にフォールバック。武器も無ければ "melee" で確定。 */
    private String rangeType;
    /** 攻撃の属性タグ（例: ["magic","fire"], ["physical"]）。
     *  将来の耐性・特効・マスタリー拡張の基盤。武器の武器カテゴリタグとは別物。 */
    private List<String> tags;
    /** アビリティ個別の距離テーブル。キーは距離(String)、値は"HIT"/"MISS"/"BONUS"。
     *  指定した距離のみ上書き。rangeType より優先される（Ability is King）。 */
    private Map<String, String> rangeOverride;
    private int apCost;
    private Check check;
    private List<String> description;
    private java.util.Map<String, com.kh.tbrr.data.models.CombatConditionModifiers> combatConditionModifiers;

    public static class Check {
        private Integer baseChance;
        private String attackerStat;
        private String defenderStat;
        private String damageDice;
        /** ステータス名 → 倍率 のマップ。複数ステータスによる複合スケーリングに対応。
         *  例: {"might": 0.5} / {"insight": 0.5, "presence": 0.5} */
        private java.util.Map<String, Double> scalings;

        public Integer getBaseChance() { return baseChance; }
        public String getAttackerStat() { return attackerStat; }
        public String getDefenderStat() { return defenderStat; }
        public String getDamageDice() { return damageDice; }
        public java.util.Map<String, Double> getScalings() { return scalings; }
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getRangeType() { return rangeType; }
    public List<String> getTags() { return tags; }
    public Map<String, String> getRangeOverride() { return rangeOverride; }
    public int getApCost() { return apCost; }

    /** プレイヤーが1戦闘で使用できる回数。null（省略）は1回、-1は無制限、1以上はその回数。
     *  0や-2以下の不正値は BattleManager 側で1回扱い（警告ログ付き）にフォールバックする。
     *  敵が使う場合は参照されない（敵は actionRules.maxUses で制御）。 */
    private Integer usesPerBattle;
    public Integer getUsesPerBattle() { return usesPerBattle; }
    public Check getCheck() { return check; }
    public List<String> getDescription() { return description; }
    public java.util.Map<String, com.kh.tbrr.data.models.CombatConditionModifiers> getCombatConditionModifiers() { return combatConditionModifiers; }

    /** 強制的に戦闘距離をこの値（0〜4）へ変更する（null なら何もしない）。
     *  - check == null の移動専用技（跳躍・テレポート・戦術的撤退等）：アクション成立時に適用。
     *  - check != null の攻撃技：既定では命中かつ無効・吸収されなかった場合のみ適用。
     *    forceDistanceOnMiss が true の場合は回避・無効・吸収時でも適用する。 */
    private Integer forceDistanceTo;
    /** true の場合、check != null の攻撃技で攻撃が外れた（かわされた）場合や
     *  属性耐性で無効・吸収された場合でも forceDistanceTo へ移動する（省略時・null は false 扱い）。 */
    private Boolean forceDistanceOnMiss;
    private Boolean inheritWeapon;

    public Boolean getInheritWeapon() { return inheritWeapon; }
    public void setInheritWeapon(Boolean inheritWeapon) { this.inheritWeapon = inheritWeapon; }

    private List<ConditionApplication> applyCombatConditions;

    public List<ConditionApplication> getApplyCombatConditions() {
        return applyCombatConditions;
    }

    public Integer getForceDistanceTo() { return forceDistanceTo; }
    public Boolean getForceDistanceOnMiss() { return forceDistanceOnMiss; }
    
    // --- 追加: 二刀流および武器自動持ち替えのフラグ ---
    private Boolean triggerOffHandAttack;
    public Boolean getTriggerOffHandAttack() { return triggerOffHandAttack; }
    
    private Boolean triggerAutoWeaponSwitch;
    public Boolean getTriggerAutoWeaponSwitch() { return triggerAutoWeaponSwitch; }

    /** true の場合、このアビリティの強制距離変更（forceDistanceTo）で距離 0 から 1 以上へ離れた際に
     *  敵の機会攻撃（VIGILANCE）を誘発する（省略時・null は false 扱い）。
     *  ※「自分が離脱する技」専用であり、敵を吹き飛ばす技には設定しないこと。 */
    private Boolean triggerOpportunityAttack;
    public Boolean getTriggerOpportunityAttack() { return triggerOpportunityAttack; }

    // --- 追加: リスト式自動アップグレード用フィールド ---
    private Map<String, String> upgrades;
    private Boolean countAbilityAsLevel;

    public Map<String, String> getUpgrades() { return upgrades; }
    public boolean isCountAbilityAsLevel() { return Boolean.TRUE.equals(countAbilityAsLevel); }

    // --- 追加: アビリティ使用時のSP増加定義 ---
    /** アビリティ使用時に発動者のSPを増加させる計算式。nullの場合はSP増加なし。 */
    private ScalingData spGain;

    public ScalingData getSpGain() { return spGain; }
    public void setSpGain(ScalingData spGain) { this.spGain = spGain; }
}
