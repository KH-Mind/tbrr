package com.kh.tbrr.ui;

import java.util.List;

import com.kh.tbrr.data.models.Player;

/**
 * ゲームUIの共通インターフェース
 * ConsoleUI と JavaFXUI の両方で実装される
 */
public interface GameUI {

	/**
	 * テキストを出力
	 */
	void print(String message);

	/**
	 * エラーメッセージを出力
	 */
	void printError(String message);

	/**
	 * 警告メッセージを出力
	 */
	void printWarning(String message);

	/**
	 * タイトルバーを表示
	 */
	void printTitleBar(String title);

	/**
	 * 区切り線を表示
	 */
	void printSeparator();

	/**
	 * 画面クリア
	 */
	void clearScreen();

	/**
	 * ユーザー入力を取得
	 */
	String getInput();

	/**
	 * ユーザー入力を取得 (プロンプト付き)
	 */
	String getInput(String prompt);

	/**
	 * 数値選択を取得
	 * 
	 * @param max 最大値
	 * @return 選択された数値 (1~max)
	 */
	int getPlayerChoice(int max);

	/**
	 * 数値選択を取得（プレイヤー情報付き）
	 * 
	 * @param max           最大値
	 * @param currentPlayer 現在のプレイヤー
	 * @return 選択された数値 (1~max)
	 */
	int getPlayerChoice(int max, Player currentPlayer);

	/**
	 * 開発者モードチェック付き選択
	 */
	int getPlayerChoiceWithDevCheck(int max, boolean checkDevMode);

	/**
	 * Yes/Noの選択を取得
	 */
	boolean getYesNo();

	/**
	 * Enterキー待機
	 */
	void waitForEnter();

	/**
	 * プレイヤーの状態を表示（HP/AP/スキル/アイテム）
	 */
	void printPlayerStatus(Player player);

	/**
	 * プレイヤーの基本ステータス（HP/AP/お金など）のみを軽量に更新する
	 */
	default void refreshPlayerBasicStatus(Player player) {
		// デフォルト実装は何もしない
	}

	/**
	 * 選択肢を表示して選択を取得
	 * 
	 * @param choices 選択肢のリスト
	 * @return 選択されたインデックス (0-based)
	 */
	int showChoices(List<String> choices);

	/**
	 * フロア情報を表示
	 * 
	 * @param floorNumber フロア番号
	 * @param areaName    エリア名
	 */
	void showFloorInfo(int floorNumber, String areaName);

	/**
	 * イベント情報を表示（GUIの専用エリアに表示）
	 * 
	 * @param eventTitle イベントのタイトル
	 */
	void showEventInfo(String eventTitle);

	/**
	 * 画像を表示（背景、立ち絵、イベント画像など）
	 * 
	 * @param imageType 画像の種類 ("background", "character", "event")
	 * @param imagePath 画像のパス
	 */
	void showImage(String imageType, String imagePath);

	/**
	 * 立ち絵の表情を変更
	 * 
	 * @param expression 表情名 (smile, sad, surprise, pain など)
	 */
	void changePortraitExpression(String expression);

	/**
	 * 立ち絵の表情を基本表情にリセット
	 */
	void resetPortraitExpression();

	/**
	 * 重要なログを表示（HP/AP/お金/アイテムの変化など）
	 * 
	 * @param message 重要なログメッセージ
	 */
	void printImportantLog(String message);

	/**
	 * UIをクローズ
	 */
	void close();

	// ========== インタラクション（ミニゲーム）用メソッド ==========

	/**
	 * サブウィンドウにカスタムコンテンツを表示するためのペインを取得
	 * コンソールUIではnullを返す
	 * 
	 * @return サブウィンドウのStackPane（またはnull）
	 */
	default Object getSubWindowPane() {
		return null;
	}

	/**
	 * インタラクション用の入力ハンドラーを設定
	 * 設定中は通常の入力処理が無効化される
	 * 
	 * @param handler 入力ハンドラー（nullで解除）
	 */
	default void setInteractionInputHandler(java.util.function.Consumer<String> handler) {
		// デフォルト実装は何もしない（コンソールUI向け）
	}

	/**
	 * 使用可能なスタンスのリストを受け取り、UIの選択肢を更新する
	 * @param stanceNames 使用可能なスタンスの表示名リスト
	 */
	default void updateAvailableStances(List<String> stanceNames) {
		// デフォルト実装は何もしない
	}

	/**
	 * スタンスのプレビュー用リスナーを設定する
	 */
	default void setStanceChangeListener(java.util.function.Consumer<String> listener) {
		// デフォルト実装は何もしない
	}

	/**
	 * 逃走コマンドの有効/無効をUIへ通知する
	 * @param canFlee true なら「逃げる」を選択可能にする
	 */
	default void updateFleeAvailability(boolean canFlee) {
		// デフォルト実装は何もしない
	}

	/**
	 * 戦闘コマンドのアビリティ選択欄を、ターン開始時の状態で作り直す。
	 * 選択は毎回「なし」に戻り、使用済みのアビリティは選択できない表示になる。
	 *
	 * @param abilityNames 所持順・名前重複排除済みのアビリティ表示名（「なし」は含まない）
	 * @param usedNames    使用済み（このターン選択不可）のアビリティ表示名。無制限モード中は空
	 */
	default void updateBattleAbilityList(List<String> abilityNames, java.util.Set<String> usedNames) {
		// デフォルト実装は何もしない
	}

	/**
	 * 引継ぎ選択画面を表示する。
	 * FatedOneが死亡したとき、この周回で得たアビリティ・特徴から1つを選ばせる。
	 * コンソールUIではスキップ（引継ぎなしでゲームオーバー）。
	 * JavaFXUIはCarryoverScreenを呼び出して選択を完了まで待機する。
	 *
	 * @param player     対象プレイヤー（選択結果が書き込まれる）
	 * @param onComplete 選択完了後のコールバック
	 */
	default void requestCarryoverSelection(Player player, Runnable onComplete) {
		// デフォルト実装: コンソールUIはスキップ（引継ぎなし扱い）
		if (onComplete != null) onComplete.run();
	}

	/**
	 * 中断セーブの有効/無効を切り替える。
	 * 死亡イベント中・引継ぎ中は false を渡してセーブを禁止する。
	 * ゲーム本編に戻ったら true で解除する。
	 *
	 * @param enabled true で中断セーブ許可、false で禁止
	 */
	default void setSuspendSaveEnabled(boolean enabled) {
		// デフォルト実装は何もしない（ConsoleUI向け）
	}

	/**
	 * サブウィンドウにゾーンマップを表示する。
	 * JavaFXUIが実装する。ConsoleUIはno-op。
	 *
	 * @param zone          ゾーン定義データ
	 * @param onNodeClicked ノードがクリックされた際に呼ばれるコールバック
	 */
	default void showZoneMap(com.kh.tbrr.data.models.ZoneData zone,
			java.util.function.Consumer<com.kh.tbrr.data.models.ZoneNode> onNodeClicked) {
		// デフォルト実装は何もしない（ConsoleUI向け）
	}

	/**
	 * ゾーンマップをサブウィンドウから消去し、通常の画像表示モードに戻す。
	 * JavaFXUIが実装する。ConsoleUIはno-op。
	 */
	default void clearZoneMap() {
		// デフォルト実装は何もしない（ConsoleUI向け）
	}
}
