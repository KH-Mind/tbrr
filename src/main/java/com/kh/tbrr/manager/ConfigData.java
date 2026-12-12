package com.kh.tbrr.manager;

/**
 * ゲームのグローバル設定データを保持するクラス
 * Gsonを使って userdata/config.json にシリアライズ・デシリアライズされる
 */
public class ConfigData {
    private double bgmVolume = 0.5;
    private double seVolume = 0.7;
    /** true: 使用済みアビリティを戦闘コマンド一覧の一番下に送る / false: 元の所持順のまま表示（config.json にキーが無い場合も true） */
    private boolean sortUsedAbilitiesToBottom = true;

    public ConfigData() {
    }

    public double getBgmVolume() {
        return bgmVolume;
    }

    public void setBgmVolume(double bgmVolume) {
        this.bgmVolume = bgmVolume;
    }

    public double getSeVolume() {
        return seVolume;
    }

    public void setSeVolume(double seVolume) {
        this.seVolume = seVolume;
    }

    public boolean isSortUsedAbilitiesToBottom() {
        return sortUsedAbilitiesToBottom;
    }

    public void setSortUsedAbilitiesToBottom(boolean sortUsedAbilitiesToBottom) {
        this.sortUsedAbilitiesToBottom = sortUsedAbilitiesToBottom;
    }
}
