package com.kh.tbrr.data.models;

public class CombatConditionData {
    private String id;
    private String name;
    private String description;
    private String type; // "BUFF", "DEBUFF", "NEUTRAL"
    private int duration; // ターン数（-1で永続）
    private String stackRule; // "ACCUMULATE", "MAX_ONLY", "REFRESH", "EXTEND" (省略時はREFRESH)
    private boolean spBlockable; // trueの場合、対象にSPが残っている間（SPで受け止め切った一撃）は付与されない（ハードCC用）
    private int defaultIntensity; // アビリティ側でintensityが省略（0）された時に適用される初期強度
    private CombatConditionModifiers modifiers;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public int getDuration() { return duration; }
    public void setDuration(int duration) { this.duration = duration; }

    public String getStackRule() { return stackRule; }
    public void setStackRule(String stackRule) { this.stackRule = stackRule; }

    public boolean isSpBlockable() { return spBlockable; }
    public void setSpBlockable(boolean spBlockable) { this.spBlockable = spBlockable; }

    public int getDefaultIntensity() { return defaultIntensity; }
    public void setDefaultIntensity(int defaultIntensity) { this.defaultIntensity = defaultIntensity; }

    public CombatConditionModifiers getModifiers() { return modifiers; }
    public void setModifiers(CombatConditionModifiers modifiers) { this.modifiers = modifiers; }
}
