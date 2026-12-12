package com.kh.tbrr.ui;

import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.kh.tbrr.manager.BattleManager;
import com.kh.tbrr.manager.ConfigManager;
import com.kh.tbrr.data.models.BattleState;
import com.kh.tbrr.data.models.EnemyData;
import com.kh.tbrr.data.models.Player;
import com.kh.tbrr.system.DeveloperMode;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.Separator;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.stage.Stage;
import javafx.util.Duration;

import javafx.scene.control.ComboBox;
import com.kh.tbrr.data.models.BattleCommand;
import com.kh.tbrr.data.models.BattleMove;

/**
 * JavaFX版UI実装（1600x900、Enterキー対応、立ち絵エリア追加）
 */
public class JavaFXUI implements GameUI {

	private Stage stage;
	private DeveloperMode developerMode;

	// ゲーム画面の主要コンポーネント
	private Label hpLabel;
	private Label apLabel;
	private Label moneyLabel;
	private TextArea messageArea;
	private ImageView eventImageView;
	private ImageView enemyImageView;
	private TextField inputField;
	private FlowPane skillsPane; // 技能アイコン表示用
	private FlowPane itemsPane; // アイテムアイコン表示用
	private FlowPane statusEffectsPane; // 状態異常アイコン表示用

	private Label characterImageLabel;

	// 画像読み込みとか
	private ImageView characterPortraitView;
	private com.kh.tbrr.manager.ImageManager imageManager;
	private Player currentPlayer;

	// マップ・イベント情報（イベント挿画エリア上部に重ねる）
	private Label mapInfoLabel;
	private Label eventInfoLabel;

	// サブウィンドウ
	private VBox subWindowBox;
	private ImageView subWindowImageView; // サブウィンドウ用画像表示
	private Scene gameScene;

	// 重要ログ置き場
	private TextArea importantLogArea;

	// 入力待機用
	private CountDownLatch inputLatch;
	private AtomicReference<String> inputResult = new AtomicReference<>("");

	// インタラクション（ミニゲーム）用入力ハンドラー
	private java.util.function.Consumer<String> interactionInputHandler;

	// バトルシステム用UIとフィールド
	private VBox battleCommandBox;
	private ComboBox<String> moveComboBox;
	private ComboBox<String> actionComboBox;
	private ComboBox<String> stanceComboBox;
	private ComboBox<String> specialComboBox;
	/** 今ターンの使用済みアビリティ表示名（specialComboBox のセル表示・選択ガード用） */
	private Set<String> usedAbilityNames = new HashSet<>();
	/** アビリティ一覧の再構築中は true（再構築に伴う onAction の誤発火で actionComboBox を壊さないため） */
	private boolean suppressSpecialAction = false;
	private Button executeTurnButton;
	private CountDownLatch battleCommandLatch;
	private AtomicReference<BattleCommand> battleCommandResult = new AtomicReference<>();
	private HBox inputBox; // inputBoxのクラスフィールド保存用
	
	private java.util.function.Consumer<String> stanceChangeListener;

	public void setStanceChangeListener(java.util.function.Consumer<String> listener) {
		this.stanceChangeListener = listener;
	}

	// 戦闘情報サブウィンドウ用コントローラー
	private BattlePanelController battlePanelController;

	// ステータス画面（カスタムダイアログ）
	private StatusScreen currentStatusScreen = null;

	public JavaFXUI(Stage stage, DeveloperMode developerMode) {
		this.stage = stage;
		this.developerMode = developerMode;
		this.imageManager = new com.kh.tbrr.manager.ImageManager(); // ← 追加
	}

	/**
	 * ゲーム画面を初期化
	 */
	public void initializeGameScreen() {
		BorderPane root = new BorderPane();
		root.setPadding(new Insets(10));
		root.setStyle("-fx-background-color: #333132;");
		// 中央エリア
		VBox leftBox = createLeftArea();
		HBox.setHgrow(leftBox, Priority.ALWAYS);

		root.setCenter(leftBox);

		// 右側（立ち絵など）
		root.setRight(createRightPanel());

		// シーン設定
		gameScene = new Scene(root, 1600, 900);
		stage.setTitle("T.B.R.R.");
		stage.setScene(gameScene);
		stage.setResizable(false);
		stage.show();

		// ★戦闘モード中のEnterキーでターン決定を実行
		gameScene.addEventHandler(javafx.scene.input.KeyEvent.KEY_PRESSED, e -> {
			if (e.getCode() == javafx.scene.input.KeyCode.ENTER
					&& battleCommandBox != null && battleCommandBox.isVisible()) {
				executeTurnButton.fire();
				e.consume();
			}
		});

		// ★追加: スクロールバーを常に表示する（二重表示防止のため内部ScrollPaneに適用）
		Platform.runLater(() -> {
			javafx.scene.Node scrollPane = messageArea.lookup(".scroll-pane");
			if (scrollPane != null) {
				scrollPane.setStyle("-fx-vbar-policy: always;");
			}

			// ★追加: テキストエリア選択時に先頭へスクロールしてしまうバグ対策
			// テキストエリア部分でのマウスクリックを完全にブロックし、スクロールバー操作のみ許可する
			disableTextClickSelection(messageArea);
			disableTextClickSelection(importantLogArea);
		});
	}

	/**
	 * 左側エリア全体（イベント挿画、メッセージ、入力）
	 */
	private VBox createLeftArea() {
		VBox leftBox = new VBox(10);
		leftBox.setPadding(new Insets(0, 10, 0, 0)); // 右側だけ10px（右パネルとの間隔）

		// ━━━ 全体を横に並べる：左列（イベント挿画 + メッセージ + 入力）+ サブウィンドウ ━━━
		HBox mainRow = new HBox(10);

		// 左列：イベント挿画、メッセージエリア、入力フィールドを縦に配置
		VBox leftColumn = new VBox(10);

		StackPane eventStackPane = createEventAreaWithOverlay();

		VBox messageBox = createMessageArea();
		VBox.setVgrow(messageBox, Priority.ALWAYS);

		HBox inputBoxLocal = createBottomInputArea();
		this.inputBox = inputBoxLocal; // フィールドに保管

		// ★バトル用コマンドエリアを生成（初期は非表示）
		battleCommandBox = createBattleCommandArea();

		leftColumn.getChildren().addAll(eventStackPane, messageBox, this.inputBox, battleCommandBox);
		HBox.setHgrow(leftColumn, Priority.NEVER); // 固定幅

		// 右列：サブウィンドウ、重要ログ置き場、テンキーエリアを含むVBox
		VBox rightColumn = createRightColumn();

		mainRow.getChildren().addAll(leftColumn, rightColumn);
		VBox.setVgrow(mainRow, Priority.ALWAYS);

		leftBox.getChildren().add(mainRow);
		return leftBox;
	}

	/**
	 * イベント挿画エリア（800×450）+ 上部に重ねるマップ/イベント情報
	 */
	private StackPane createEventAreaWithOverlay() {
		StackPane stackPane = new StackPane();
		stackPane.setPrefSize(804, 454);
		stackPane.setMaxSize(804, 454);
		stackPane.setMinSize(804, 454);
		stackPane.setStyle(
				"-fx-background-color: #2b2b2b; " +
						"-fx-border-color: #666666; " +
						"-fx-border-width: 2px;");

		// 背景：イベント画像エリア（800×450）
		eventImageView = new ImageView();
		eventImageView.setFitWidth(800);
		eventImageView.setFitHeight(450);
		eventImageView.setPreserveRatio(false);
		eventImageView.setSmooth(true);
		eventImageView.setStyle(
				"-fx-background-color: #2b2b2b;");

		// ★追加: 敵画像エリア (背景の上に重ねる)
		enemyImageView = new ImageView();
		enemyImageView.setFitWidth(800);
		enemyImageView.setFitHeight(450);
		enemyImageView.setPreserveRatio(true);
		enemyImageView.setSmooth(true);
		enemyImageView.setVisible(false);
		StackPane.setAlignment(enemyImageView, Pos.CENTER);

		// 上部オーバーレイ：マップ情報とイベント情報（内側に配置）
		// 上部オーバーレイ：マップ情報とイベント情報（1行表示、マップ画像の上に重ねて配置）
		HBox overlayBox = new HBox(30);
		overlayBox.setAlignment(Pos.CENTER_LEFT);
		overlayBox.setPadding(new Insets(5, 10, 5, 10)); // 上下5px、左右10px
		overlayBox.setStyle("-fx-background-color: rgba(0, 0, 0, 0.6);"); // 透過率60%の黒
		overlayBox.setPrefHeight(35); // 1行分の高さ
		overlayBox.setMaxHeight(35);
		overlayBox.setMaxWidth(784); // 内側に収める（804-20）

		// マップ情報ラベル（1行表示）
		mapInfoLabel = new Label("フロア1 | 現在の地形：エリア名");
		mapInfoLabel.setStyle("-fx-text-fill: white; -fx-font-size: 16px; -fx-font-weight: bold;");

		// イベント情報ラベル（1行表示）
		eventInfoLabel = new Label("現在のイベント情報：（イベント情報）");
		eventInfoLabel.setStyle("-fx-text-fill: white; -fx-font-size: 16px; -fx-font-weight: bold;");

		overlayBox.getChildren().addAll(mapInfoLabel, eventInfoLabel);
		StackPane.setAlignment(overlayBox, Pos.TOP_LEFT);
		StackPane.setMargin(overlayBox, new Insets(10)); // 枠の内側に配置

		stackPane.getChildren().addAll(eventImageView, enemyImageView, overlayBox);
		return stackPane;
	}

	/**
	 * サブウィンドウ（正方形：450×450固定）
	 */
	private VBox createSubWindow() {
		VBox subWindow = new VBox(0); // 間隔を0に変更
		subWindow.setPadding(new Insets(0)); // パディングも0に変更
		subWindow.setStyle(
				"-fx-background-color: #2b2b2b; " +
						"-fx-border-color: #666666; " +
						"-fx-border-width: 2px;");
		subWindow.setPrefWidth(454);
		subWindow.setMaxWidth(454);
		subWindow.setMinWidth(454);
		subWindow.setPrefHeight(454);
		subWindow.setMinHeight(454);
		subWindow.setMaxHeight(454);

		// サブウィンドウ用画像表示エリア
		subWindowImageView = new ImageView();
		subWindowImageView.setFitWidth(450); // 枠いっぱいに表示
		subWindowImageView.setFitHeight(450); // 正方形いっぱいに表示
		subWindowImageView.setPreserveRatio(false);
		subWindowImageView.setSmooth(true);
		subWindowImageView.setStyle("-fx-background-color: #2b2b2b;");

		subWindow.getChildren().add(subWindowImageView); // 画像のみ追加
		return subWindow;
	}

	/**
	 * 右列全体（サブウィンドウ + 重要ログ置き場 + テンキーエリア）
	 */
	private VBox createRightColumn() {
		VBox rightColumn = new VBox(10);

		// サブウィンドウ（450×450固定）
		subWindowBox = createSubWindow();

		// 重要ログ置き場（可変サイズ、残りのスペースを埋める）
		VBox importantLogBox = createImportantLogArea();
		VBox.setVgrow(importantLogBox, Priority.ALWAYS); // 残りのスペースを埋める

		// テンキーエリア
		VBox numpadContainer = createNumpadArea();

		rightColumn.getChildren().addAll(subWindowBox, importantLogBox, numpadContainer);
		return rightColumn;
	}

	/**
	 * テンキーボタンクリック時の処理
	 */
	private void handleNumpadButtonClick(String buttonText) {
		Platform.runLater(() -> {
			switch (buttonText) {
				case "D":
					// 入力フィールドをクリア
					inputField.clear();
					break;
				case "E":
					// エンター処理（決定）
					if (inputLatch != null) {
						inputResult.set(inputField.getText().trim());
						inputField.clear();
						inputLatch.countDown();
					}
					break;
				default:
					// 数字を追加
					inputField.appendText(buttonText);
					break;
			}
		});
	}

	/**
	 * 重要ログ置き場を作成
	 */
	private VBox createImportantLogArea() {
		VBox logBox = new VBox(0);
		logBox.setPadding(new Insets(0));
		logBox.setStyle("-fx-background-color: #2b2b2b;");
		logBox.setPrefWidth(454);
		logBox.setMaxWidth(454);
		logBox.setMinWidth(454);
		// 高さは可変（VBox.setVgrowで制御）

		importantLogArea = new TextArea();
		importantLogArea.setEditable(false);
		importantLogArea.setFocusTraversable(false);
		importantLogArea.setWrapText(true);
		importantLogArea.setFont(Font.font("MS Gothic", 14));
		importantLogArea.setStyle("-fx-control-inner-background: #2b2b2b; -fx-text-fill: #cccccc;");
		VBox.setVgrow(importantLogArea, Priority.ALWAYS);

		logBox.getChildren().add(importantLogArea);
		return logBox;
	}

	/**
	 * テンキーエリアを作成（VBoxで返す）
	 * レイアウト:
	 * [7][8][9] [？][↑][？] [設定]
	 * [4][5][6] [←][○][→] [ステ]
	 * [1][2][3] [？][↓][？]
	 * [0][D][E]
	 */
	private VBox createNumpadArea() {
		VBox container = new VBox(0);
		container.setStyle("-fx-background-color: #2b2b2b;");
		container.setPadding(new Insets(10));

		GridPane numpad = new GridPane();
		numpad.setHgap(0);
		numpad.setVgap(0);

		int buttonSize = 35;
		int wideButtonWidth = buttonSize * 3; // 105px

		// 数字ボタンとD, E
		String[][] buttonDef = {
				{ "7", "0", "0", "1" }, { "8", "1", "0", "1" }, { "9", "2", "0", "1" },
				{ "4", "0", "1", "1" }, { "5", "1", "1", "1" }, { "6", "2", "1", "1" },
				{ "1", "0", "2", "1" }, { "2", "1", "2", "1" }, { "3", "2", "2", "1" },
				{ "0", "0", "3", "1" }, { "D", "1", "3", "1" }, { "E", "2", "3", "1" }
		};

		for (String[] def : buttonDef) {
			String text = def[0];
			int col = Integer.parseInt(def[1]);
			int row = Integer.parseInt(def[2]);
			int colspan = Integer.parseInt(def[3]);

			Button btn = new Button(text);
			btn.setPrefSize(buttonSize, buttonSize);
			btn.setMinSize(buttonSize, buttonSize);
			btn.setMaxSize(buttonSize, buttonSize);
			btn.setFont(Font.font("MS Gothic", 14));
			btn.setOnAction(e -> handleNumpadButtonClick(text));

			numpad.add(btn, col, row, colspan, 1);
		}

		// ================== 十字キーパッド（3x3グリッド） ==================
		// 配置: 列3-5, 行0-2
		// [？][↑][？] (row 0)
		// [←][○][→] (row 1)
		// [？][↓][？] (row 2)

		// 将来拡張用プレースホルダー（左上）
		Button placeholder1 = createPlaceholderButton(" ", buttonSize);
		GridPane.setMargin(placeholder1, new Insets(0, 0, 0, 10));
		numpad.add(placeholder1, 3, 0);

		// ↑ボタン
		Button upBtn = new Button("↑");
		upBtn.setPrefSize(buttonSize, buttonSize);
		upBtn.setMinSize(buttonSize, buttonSize);
		upBtn.setMaxSize(buttonSize, buttonSize);
		upBtn.setFont(Font.font("Meiryo", 14));
		upBtn.setOnAction(e -> handleDirectionButtonClick("UP"));
		numpad.add(upBtn, 4, 0);

		// 将来拡張用プレースホルダー（右上）
		Button placeholder2 = createPlaceholderButton(" ", buttonSize);
		numpad.add(placeholder2, 5, 0);

		// ←ボタン
		Button leftBtn = new Button("←");
		leftBtn.setPrefSize(buttonSize, buttonSize);
		leftBtn.setMinSize(buttonSize, buttonSize);
		leftBtn.setMaxSize(buttonSize, buttonSize);
		leftBtn.setFont(Font.font("Meiryo", 14));
		leftBtn.setOnAction(e -> handleDirectionButtonClick("LEFT"));
		GridPane.setMargin(leftBtn, new Insets(0, 0, 0, 10));
		numpad.add(leftBtn, 3, 1);

		// ○ボタン（決定/連打用）
		Button actionBtn = new Button("○");
		actionBtn.setPrefSize(buttonSize, buttonSize);
		actionBtn.setMinSize(buttonSize, buttonSize);
		actionBtn.setMaxSize(buttonSize, buttonSize);
		actionBtn.setFont(Font.font("Meiryo", 14));
		actionBtn.setOnAction(e -> handleDirectionButtonClick("ACTION"));
		numpad.add(actionBtn, 4, 1);

		// →ボタン
		Button rightBtn = new Button("→");
		rightBtn.setPrefSize(buttonSize, buttonSize);
		rightBtn.setMinSize(buttonSize, buttonSize);
		rightBtn.setMaxSize(buttonSize, buttonSize);
		rightBtn.setFont(Font.font("Meiryo", 14));
		rightBtn.setOnAction(e -> handleDirectionButtonClick("RIGHT"));
		numpad.add(rightBtn, 5, 1);

		// 将来拡張用プレースホルダー（左下）
		Button placeholder3 = createPlaceholderButton(" ", buttonSize);
		GridPane.setMargin(placeholder3, new Insets(0, 0, 0, 10));
		numpad.add(placeholder3, 3, 2);

		// ↓ボタン
		Button downBtn = new Button("↓");
		downBtn.setPrefSize(buttonSize, buttonSize);
		downBtn.setMinSize(buttonSize, buttonSize);
		downBtn.setMaxSize(buttonSize, buttonSize);
		downBtn.setFont(Font.font("Meiryo", 14));
		downBtn.setOnAction(e -> handleDirectionButtonClick("DOWN"));
		numpad.add(downBtn, 4, 2);

		// 将来拡張用プレースホルダー（右下）
		Button placeholder4 = createPlaceholderButton(" ", buttonSize);
		numpad.add(placeholder4, 5, 2);

		// ================== 設定・ステータスボタン（6列目、縦配置） ==================

		// 設定ボタン（row 0）
		Button configBtn = new Button("設定");
		configBtn.setPrefSize(wideButtonWidth, buttonSize);
		configBtn.setMinSize(wideButtonWidth, buttonSize);
		configBtn.setMaxSize(wideButtonWidth, buttonSize);
		configBtn.setFont(Font.font("MS Gothic", 14));
		configBtn.setOnAction(e -> showConfigDialog());
		GridPane.setMargin(configBtn, new Insets(0, 0, 0, 10));
		numpad.add(configBtn, 6, 0, 1, 1);

		// ステータスボタン（row 1）
		Button statusBtn = new Button("ステータス");
		statusBtn.setPrefSize(wideButtonWidth, buttonSize);
		statusBtn.setMinSize(wideButtonWidth, buttonSize);
		statusBtn.setMaxSize(wideButtonWidth, buttonSize);
		statusBtn.setFont(Font.font("MS Gothic", 14));
		statusBtn.setOnAction(e -> showStatusDialog());
		GridPane.setMargin(statusBtn, new Insets(0, 0, 0, 10));
		numpad.add(statusBtn, 6, 1, 1, 1);

		// 装備ボタン（row 2）
		Button equipBtn = new Button("装備");
		equipBtn.setPrefSize(wideButtonWidth, buttonSize);
		equipBtn.setMinSize(wideButtonWidth, buttonSize);
		equipBtn.setMaxSize(wideButtonWidth, buttonSize);
		equipBtn.setFont(Font.font("MS Gothic", 14));
		equipBtn.setOnAction(e -> showEquipmentPanel());
		GridPane.setMargin(equipBtn, new Insets(0, 0, 0, 10));
		numpad.add(equipBtn, 6, 2, 1, 1);

		// 将来拡張用プレースホルダー（6列目 row 3）
		Button placeholder = createPlaceholderButton("未定", buttonSize);
		placeholder.setPrefSize(wideButtonWidth, buttonSize);
		placeholder.setMinSize(wideButtonWidth, buttonSize);
		placeholder.setMaxSize(wideButtonWidth, buttonSize);
		GridPane.setMargin(placeholder, new Insets(0, 0, 0, 10));
		numpad.add(placeholder, 6, 3, 1, 1);

		container.getChildren().add(numpad);
		return container;
	}

	/**
	 * 将来拡張用のプレースホルダーボタンを作成
	 */
	private Button createPlaceholderButton(String text, int size) {
		Button btn = new Button(text);
		btn.setPrefSize(size, size);
		btn.setMinSize(size, size);
		btn.setMaxSize(size, size);
		btn.setFont(Font.font("MS Gothic", 11));
		btn.setDisable(true);
		btn.setStyle("-fx-background-color: #555555; -fx-text-fill: #888888;");
		return btn;
	}

	/**
	 * 方向ボタン・アクションボタンのクリック処理
	 */
	private void handleDirectionButtonClick(String direction) {
		Platform.runLater(() -> {
			// インタラクション実行中の場合はイベントをディスパッチ
			if (interactionInputHandler != null) {
				interactionInputHandler.accept(direction);
				return;
			}

			// 通常時はEnter相当（ACTION）または無視
			if ("ACTION".equals(direction)) {
				// Enterと同等の処理
				if (inputLatch != null) {
					inputResult.set(inputField.getText().trim());
					inputField.clear();
					inputLatch.countDown();
				}
			}
			// 方向キーは通常時は何もしない（将来的にメニュー操作等に使用可能）
		});
	}

	/**
	 * メッセージエリア
	 */
	private VBox createMessageArea() {
		VBox messageBox = new VBox(0);
		messageBox.setStyle("-fx-background-color: #2b2b2b;");
		messageBox.setPadding(new Insets(0));

		messageArea = new TextArea();
		messageArea.setEditable(false);
		messageArea.setFocusTraversable(false);
		messageArea.setWrapText(true);
		messageArea.setFont(Font.font("MS Gothic", 16));
		messageArea.setStyle("-fx-control-inner-background: #2b2b2b; -fx-text-fill: white;");
		VBox.setVgrow(messageArea, Priority.ALWAYS);

		messageBox.getChildren().add(messageArea);
		return messageBox;
	}

	/**
	 * 戦闘コマンド選択エリアを作成（初期非表示）
	 */
	private VBox createBattleCommandArea() {
		VBox container = new VBox(5);
		container.setPadding(new Insets(10));
		container.setPrefWidth(804);
		container.setMaxWidth(804);
		container.setStyle("-fx-background-color: #2b2b2b; -fx-border-color: #555; -fx-border-width: 1px;");
		container.setVisible(false);
		container.setManaged(false);

		HBox controlRow = new HBox(10);
		controlRow.setAlignment(Pos.CENTER_LEFT);

		moveComboBox = new ComboBox<>();
		moveComboBox.setPrefWidth(90);
		moveComboBox.setMinWidth(Region.USE_PREF_SIZE);
		moveComboBox.getItems().addAll(BattleMove.labels());
		moveComboBox.setValue(BattleMove.STOP.getLabel());

		actionComboBox = new ComboBox<>();
		actionComboBox.setPrefWidth(90);
		actionComboBox.setMinWidth(Region.USE_PREF_SIZE);
		actionComboBox.getItems().addAll("攻撃", "全力移動", "防御", "逃げる");
		actionComboBox.setValue("攻撃");

		stanceComboBox = new ComboBox<>();
		stanceComboBox.setPrefWidth(120);
		stanceComboBox.setMinWidth(Region.USE_PREF_SIZE);
		stanceComboBox.getItems().addAll("なし");
		stanceComboBox.setValue("なし");
		stanceComboBox.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
			if (stanceChangeListener != null && newVal != null) {
				stanceChangeListener.accept(newVal);
			}
		});

		specialComboBox = new ComboBox<>();
		specialComboBox.setPrefWidth(150); // 長い技名が見切れないように幅を広げる
		specialComboBox.setMinWidth(Region.USE_PREF_SIZE);
		specialComboBox.getItems().add("なし");
		specialComboBox.setValue("なし");
		specialComboBox.setOnAction(e -> {
			if (suppressSpecialAction) {
				return;
			}
			if (!"なし".equals(specialComboBox.getValue())) {
				actionComboBox.setValue("攻撃");
				actionComboBox.setDisable(true);
			} else {
				actionComboBox.setDisable(false);
			}
		});
		// 使用済みアビリティは「［済］」付きのグレー表示にして選択不可にする
		specialComboBox.setCellFactory(listView -> new ListCell<String>() {
			@Override
			protected void updateItem(String item, boolean empty) {
				super.updateItem(item, empty);
				// セルは再利用されるため、使用済みでない場合は disable・スタイルを必ず解除する
				boolean used = !empty && item != null && usedAbilityNames.contains(item);
				setText(empty || item == null ? null : (used ? "［済］" + item : item));
				setDisable(used);
				setStyle(used ? "-fx-text-fill: #888888;" : "");
			}
		});
		// キーボード上下・ホイールで使用済み項目に合わせられた場合は、直前値（なければ「なし」）へ非同期で差し戻す
		specialComboBox.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
			if (!suppressSpecialAction && newVal != null && usedAbilityNames.contains(newVal)) {
				String revertTo = (oldVal != null && !usedAbilityNames.contains(oldVal)) ? oldVal : "なし";
				Platform.runLater(() -> specialComboBox.setValue(revertTo));
			}
		});

		executeTurnButton = new Button("決定");
		executeTurnButton.setFont(Font.font("MS Gothic", 14));
		executeTurnButton.setMinWidth(Region.USE_PREF_SIZE);
		executeTurnButton.setOnAction(e -> {
			if (battleCommandLatch != null) {
				BattleCommand cmd = new BattleCommand(
						moveComboBox.getValue(),
						actionComboBox.getValue(),
						stanceComboBox.getValue(),
						specialComboBox.getValue());
				battleCommandResult.set(cmd);
				battleCommandLatch.countDown();
			}
		});

		controlRow.getChildren().addAll(
				createLabeledControl("ムーブ:", moveComboBox),
				createLabeledControl("アクション:", actionComboBox),
				createLabeledControl("スタンス:", stanceComboBox),
				createLabeledControl("アビリティ:", specialComboBox),
				executeTurnButton);

		container.getChildren().add(controlRow);
		return container;
	}

	/**
	 * 戦闘コマンド行用の「白文字ラベル＋コントロール」小グループを作成する
	 */
	private HBox createLabeledControl(String labelText, javafx.scene.Node control) {
		Label label = new Label(labelText);
		label.setStyle("-fx-text-fill: white;");
		label.setMinWidth(Region.USE_PREF_SIZE);
		HBox group = new HBox(4, label, control);
		group.setAlignment(Pos.CENTER_LEFT);
		return group;
	}

	/**
	 * 戦闘モードのUI切り替え（選択肢エリアとコマンドエリアの切り替え）
	 */
	public void setBattleMode(boolean isBattle) {
		Platform.runLater(() -> {
			if (inputBox != null && battleCommandBox != null) {
				inputBox.setVisible(!isBattle);
				inputBox.setManaged(!isBattle);
				battleCommandBox.setVisible(isBattle);
				battleCommandBox.setManaged(isBattle);

				if (isBattle) {
					// アビリティ一覧は BattleManager からターン開始ごとに updateBattleAbilityList で渡される
					moveComboBox.setValue(BattleMove.STOP.getLabel());
					actionComboBox.setValue("攻撃");
					stanceComboBox.setValue("なし");
					specialComboBox.setValue("なし");
				}
			}
		});
	}

	/**
	 * プレイヤーのバトルコマンド入力を待機して取得する
	 */
	public BattleCommand getBattleCommand() {
		battleCommandLatch = new CountDownLatch(1);
		battleCommandResult.set(null);

		try {
			battleCommandLatch.await();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return null;
		}
		return battleCommandResult.get();
	}

	/**
	 * 下部入力エリアを作成（右パネルを貫通させない）
	 */
	private HBox createBottomInputArea() {
		HBox bottomBox = new HBox(10);
		bottomBox.setPadding(new Insets(0));
		bottomBox.setStyle("-fx-background-color: #2b2b2b;");
		bottomBox.setAlignment(Pos.CENTER_LEFT);

		inputField = new TextField();
		inputField.setPromptText("選択肢の番号を入力してEnter（Enterだけで次へ）");
		inputField.setFont(Font.font("MS Gothic", 14));
		inputField.setPrefHeight(35);
		HBox.setHgrow(inputField, Priority.ALWAYS);

		inputField.setOnAction(e -> {
			String input = inputField.getText().trim();
			if (inputLatch != null) {
				inputResult.set(input);
				inputField.clear();
				inputLatch.countDown();
			}
		});

		bottomBox.getChildren().add(inputField);
		return bottomBox;
	}

	/**
	 * 右側パネルを作成（HP/AP、スキル、アイテム、立ち絵）
	 */
	private VBox createRightPanel() {
		VBox rightPanel = new VBox(10);
		rightPanel.setPadding(new Insets(10)); // 内部マージン復活
		rightPanel.setPrefWidth(308);
		rightPanel.setMaxWidth(308);
		rightPanel.setStyle("-fx-background-color: #f0f0f0; -fx-border-color: #cccccc;");

		// HP/AP/お金表示（最上部・横並び）
		HBox statusBox = new HBox(15);
		statusBox.setAlignment(Pos.CENTER);
		statusBox.setPadding(new Insets(8));
		statusBox.setStyle("-fx-background-color: #e8e8e8; -fx-border-color: #aaaaaa; -fx-border-width: 1px;");

		hpLabel = new Label("HP: 100/100");
		hpLabel.setStyle("-fx-text-fill: #ff6666; -fx-font-size: 14px; -fx-font-weight: bold;");

		apLabel = new Label("AP: 20/20");
		apLabel.setStyle("-fx-text-fill: #6666ff; -fx-font-size: 14px; -fx-font-weight: bold;");

		moneyLabel = new Label("銀貨: 30/100");
		moneyLabel.setStyle("-fx-text-fill: #666666; -fx-font-size: 14px; -fx-font-weight: bold;");

		statusBox.getChildren().addAll(hpLabel, apLabel, moneyLabel);

		// 技能表示（アイコン横8列表示、白枠なし）
		skillsPane = new FlowPane(4, 4); // 水平・垂直間隔4px
		skillsPane.setPrefWidth(284); // 32*8 + 4*7 = 284px
		skillsPane.setPrefHeight(68); // 2行分: 32*2 + 4 = 68px
		skillsPane.setStyle("-fx-background-color: transparent;");

		// 所持品表示（アイコン横8列表示、白枠なし）
		itemsPane = new FlowPane(4, 4); // 水平・垂直間隔4px
		itemsPane.setPrefWidth(284); // 32*8 + 4*7 = 284px
		itemsPane.setPrefHeight(68); // 2行分: 32*2 + 4 = 68px
		itemsPane.setStyle("-fx-background-color: transparent;");

		// 状態異常表示（アイコン横8列表示、白枠なし）
		statusEffectsPane = new FlowPane(4, 4); // 水平・垂直間隔4px
		statusEffectsPane.setPrefWidth(284); // 32*8 + 4*7 = 284px
		statusEffectsPane.setPrefHeight(68); // 2行分: 32*2 + 4 = 68px
		statusEffectsPane.setStyle("-fx-background-color: transparent;");

		// 立ち絵エリア
		characterPortraitView = new ImageView();
		characterPortraitView.setFitWidth(288);
		characterPortraitView.setFitHeight(512);
		characterPortraitView.setPreserveRatio(true);
		characterPortraitView.setStyle(
				"-fx-background-color: #e0e0e0; " +
						"-fx-border-color: #999999; " +
						"-fx-border-width: 2px;");
		VBox.setVgrow(characterPortraitView, Priority.ALWAYS);

		rightPanel.getChildren().addAll(
				statusBox,
				new Separator(),
				skillsPane,
				new Separator(),
				itemsPane,
				new Separator(),
				statusEffectsPane,
				new Separator(),
				characterPortraitView);

		return rightPanel;
	}

	// ========================================
	// GameUIインターフェースの実装
	// ========================================

	@Override
	public void print(String message) {
		Platform.runLater(() -> {
			messageArea.appendText(message + "\n");
			// ★改善: PauseTransitionで少し待ってからスクロール（レイアウト更新待ち）
			PauseTransition pause = new PauseTransition(Duration.millis(50));
			pause.setOnFinished(e -> {
				messageArea.positionCaret(messageArea.getText().length()); // 末尾にキャレットを合わせる
				messageArea.setScrollTop(Double.MAX_VALUE); // 強制的に最下部へ
			});
			pause.play();
		});
	}

	@Override
	public void printError(String message) {
		print("【エラー】" + message);
	}

	@Override
	public void printWarning(String message) {
		print("【警告】" + message);
	}

	@Override
	public void printTitleBar(String title) {
		Platform.runLater(() -> {
			messageArea.appendText("\n" + "╔".repeat(40) + "\n");
			messageArea.appendText(" " + title + "\n");
			messageArea.appendText("╔".repeat(40) + "\n");
			messageArea.setScrollTop(Double.MAX_VALUE);
		});
	}

	@Override
	public void printSeparator() {
		print("─".repeat(40));
	}

	@Override
	public void clearScreen() {
		Platform.runLater(() -> {
			messageArea.clear();
		});
	}

	@Override
	public String getInput() {
		return getInput("");
	}

	@Override
	public String getInput(String prompt) {
		while (true) {
			if (prompt != null && !prompt.isEmpty()) {
				print(prompt);
			}

			inputLatch = new CountDownLatch(1);
			inputResult.set("");

			Platform.runLater(() -> inputField.requestFocus());

			try {
				inputLatch.await();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return "";
			}

			String result = inputResult.get();

			// 開発者コマンドのチェック
			if (result != null && !result.isEmpty()) {
				String lowerInput = result.trim().toLowerCase();

				// 開発者コマンドの判定（admin, dev, admin on/off, debug on/off, helper on/off, player.*/game.*/enemy.*）
				// game.* / enemy.* は開発者モードON時のみ通す
				boolean isDevCmd = lowerInput.equals("admin") ||
						lowerInput.equals("dev") ||
						lowerInput.equals("admin on") ||
						lowerInput.equals("admin off") ||
						lowerInput.equals("debug on") ||
						lowerInput.equals("debug off") ||
						lowerInput.equals("helper on") ||
						lowerInput.equals("helper off") ||
						lowerInput.equals("unlimited on") ||
						lowerInput.equals("unlimited off") ||
						lowerInput.startsWith("player.") ||
						(developerMode != null && developerMode.isEnabled() &&
							(lowerInput.startsWith("game.") || lowerInput.startsWith("enemy.")));

				if (isDevCmd) {
					if (developerMode != null) {
						Player currentPlayer = developerMode.getCurrentPlayer();
						developerMode.handleDevCommand(result, currentPlayer);
					}
					continue;
				}
			}

			return result;
		}
	}

	/**
	 * 内部実装：再帰的に入力を受け付ける
	 */

	@Override
	public int getPlayerChoice(int max) {
		return getPlayerChoice(max, null);
	}

	@Override
	public int getPlayerChoice(int max, Player currentPlayer) {
		return getPlayerChoiceInternal(max, currentPlayer, true);
	}

	@Override
	public int getPlayerChoiceWithDevCheck(int max, boolean checkDevMode) {
		return getPlayerChoice(max);
	}

	private int getPlayerChoiceInternal(int max, Player currentPlayer, boolean firstCall) {
		if (firstCall) {
			print("選択してください (1-" + max + "): ");
		}

		inputLatch = new CountDownLatch(1);
		AtomicInteger result = new AtomicInteger(-1);

		Platform.runLater(() -> inputField.requestFocus());

		try {
			inputLatch.await();
			String input = inputResult.get();

			// 開発者コマンドのチェック
			if (input != null && !input.isEmpty()) {
				String lowerInput = input.trim().toLowerCase();

				// admin/dev トグルは常時通す（devOFF時も有効）
				if (lowerInput.equals("admin") || lowerInput.equals("dev")) {
					if (developerMode != null) {
						developerMode.handleDevCommand(input, currentPlayer);
					}
					return getPlayerChoiceInternal(max, currentPlayer, false);
				}

				// B案: devモーONかつ数値でない入力は全てhandleDevCommandに渡す
				// （statusコマンドは後ブロックで処理されるため、先に数値チェックを行う）
				if (developerMode != null && developerMode.isEnabled()
						&& !lowerInput.matches("\\d+")
						&& !lowerInput.equals("status") && !lowerInput.equals("ステータス") && !lowerInput.equals("s")) {
					developerMode.handleDevCommand(input, currentPlayer);
					return getPlayerChoiceInternal(max, currentPlayer, false);
				}
			}

			if (input == null || input.isEmpty()) {
				print("⚠ 入力が空です。もう一度入力してください。");
				return getPlayerChoiceInternal(max, currentPlayer, false);
			}

			// ステータス確認コマンド（開発者モード不要）
			if (currentPlayer != null && !input.matches("\\d+")) {
				String lowerInput = input.trim().toLowerCase();
				if (lowerInput.equals("status") || lowerInput.equals("ステータス") || lowerInput.equals("s")) {
					print("━━━━━━━━━━━━━━━━━━━━━━━━");
					print(currentPlayer.getCharacterSheet());
					print("━━━━━━━━━━━━━━━━━━━━━━━━");
					print(""); // 空行を追加
					return getPlayerChoiceInternal(max, currentPlayer, false);
				}
			}

			try {
				int choice = Integer.parseInt(input);
				if (choice >= 1 && choice <= max) {
					result.set(choice);
				} else {
					print("⚠ 無効な選択です（範囲外: 1-" + max + "）");
					return getPlayerChoiceInternal(max, currentPlayer, false);
				}
			} catch (NumberFormatException e) {
				print("⚠ 無効な入力です（数値を入力してください）");
				return getPlayerChoiceInternal(max, currentPlayer, false);
			}

		} catch (InterruptedException e) {
			print("⚠ 入力待機中にエラーが発生しました");
			e.printStackTrace();
			return getPlayerChoiceInternal(max, currentPlayer, false);
		}

		return result.get();
	}

	@Override
	public boolean getYesNo() {

		CountDownLatch latch = new CountDownLatch(1);
		AtomicReference<Boolean> result = new AtomicReference<>(false);

		Platform.runLater(() -> {
			javafx.scene.control.Alert alert = new javafx.scene.control.Alert(
					javafx.scene.control.Alert.AlertType.CONFIRMATION);
			alert.setTitle("確認");
			alert.setHeaderText(null);
			alert.setContentText("よろしいですか？");

			javafx.scene.control.ButtonType yesButton = new javafx.scene.control.ButtonType("はい",
					javafx.scene.control.ButtonBar.ButtonData.YES);
			javafx.scene.control.ButtonType noButton = new javafx.scene.control.ButtonType("いいえ",
					javafx.scene.control.ButtonBar.ButtonData.NO);
			alert.getButtonTypes().setAll(yesButton, noButton);

			alert.showAndWait().ifPresent(buttonType -> {
				result.set(buttonType == yesButton);
				latch.countDown();
			});
		});

		try {
			latch.await();
		} catch (InterruptedException e) {
			e.printStackTrace();
		}

		return result.get();
	}

	public void waitForEnter() {
		print("（Enterキーを押して続ける）");
		print("");
		getInput();
	}

	@Override
	public void printPlayerStatus(Player player) {
		this.currentPlayer = player; // ここで現在のプレイヤーインスタンスを保持する
		Platform.runLater(() -> {
			// HP/AP/銀貨更新
			hpLabel.setText(String.format("HP: %s/%s",
					player.getCurrentHP(), player.getEffectiveMaxHp()));
			apLabel.setText(String.format("AP: %s/%s",
					player.getCurrentAP(), player.getEffectiveMaxAp()));

			moneyLabel.setText(String.format("銀貨: %s/%s",
					player.getMoney(), player.getEffectiveMaxMoney()));

			// スキル表示（アイコン表示）
			List<String> skills = player.getEffectiveSkills();
			skillsPane.getChildren().clear();
			if (skills != null && !skills.isEmpty()) {
				for (String skillName : skills) {
					ImageView iconView = createSkillIconView(skillName);
					if (iconView != null) {
						skillsPane.getChildren().add(iconView);
					}
				}
			} else {
				// スキルがない場合は「なし」ラベルを表示
				Label noSkillLabel = new Label("（なし）");
				noSkillLabel.setStyle("-fx-text-fill: #999999; -fx-font-size: 11px;");
				skillsPane.getChildren().add(noSkillLabel);
			}

			// アイテム表示（アイコン表示）
			List<String> itemIds = player.getInventory();
			itemsPane.getChildren().clear();
			if (itemIds != null && !itemIds.isEmpty()) {
				boolean hasDisplayable = false;
				for (String itemId : itemIds) {
					com.kh.tbrr.data.models.Item item = com.kh.tbrr.data.ItemRegistry.getItemById(itemId);
					if (item != null) {
						String cat = item.getEquipmentCategory();
						if ("WEAPON".equalsIgnoreCase(cat) || "ACCESSORY".equalsIgnoreCase(cat)) {
							continue; // 装備品は対象外（将来の専用UIで表示）
						}
					}

					ImageView iconView = createItemIconView(itemId);
					if (iconView != null) {
						itemsPane.getChildren().add(iconView);
						hasDisplayable = true;
					}
				}

				if (!hasDisplayable) {
					Label noItemLabel = new Label("（なし）");
					noItemLabel.setStyle("-fx-text-fill: #999999; -fx-font-size: 11px;");
					itemsPane.getChildren().add(noItemLabel);
				}
			} else {
				// アイテムがない場合は「なし」ラベルを表示
				Label noItemLabel = new Label("（なし）");
				noItemLabel.setStyle("-fx-text-fill: #999999; -fx-font-size: 11px;");
				itemsPane.getChildren().add(noItemLabel);
			}

			// 状態異常表示（アイコン表示）
			java.util.Map<String, Integer> statusEffects = player.getStatusEffects();
			statusEffectsPane.getChildren().clear();
			if (statusEffects != null && !statusEffects.isEmpty()) {
				for (java.util.Map.Entry<String, Integer> entry : statusEffects.entrySet()) {
					String effectId = entry.getKey();
					int value = entry.getValue();
					ImageView iconView = createStatusEffectIconView(effectId, value);
					if (iconView != null) {
						statusEffectsPane.getChildren().add(iconView);
					}
				}
			} else {
				// 状態異常がない場合は「なし」ラベルを表示
				Label noStatusLabel = new Label("（状態：元気）");
				noStatusLabel.setStyle("-fx-text-fill: #999999; -fx-font-size: 11px;");
				statusEffectsPane.getChildren().add(noStatusLabel);
			}

			// 立ち絵の更新
			updatePortrait(player);
		});
	}

	@Override
	public void refreshPlayerBasicStatus(Player player) {
		this.currentPlayer = player;
		Platform.runLater(() -> {
			if (hpLabel != null && apLabel != null && moneyLabel != null) {
				hpLabel.setText(String.format("HP: %s/%s", player.getCurrentHP(), player.getEffectiveMaxHp()));
				apLabel.setText(String.format("AP: %s/%s", player.getCurrentAP(), player.getEffectiveMaxAp()));
				moneyLabel.setText(String.format("銀貨: %s/%s", player.getMoney(), player.getEffectiveMaxMoney()));
			}
		});
	}

	/**
	 * 技能アイコンを作成する
	 * 
	 * @param skillName 技能名
	 * @return アイコンImageView
	 */
	private ImageView createSkillIconView(String skillName) {
		Image icon = com.kh.tbrr.manager.IconHelper.loadSkillIcon(skillName);
		if (icon == null) {
			return null;
		}

		ImageView iconView = new ImageView(icon);
		iconView.setFitWidth(32);
		iconView.setFitHeight(32);
		iconView.setPreserveRatio(true);

		// ツールチップで技能の詳細説明を表示
		String description = com.kh.tbrr.manager.IconHelper.getSkillDescription(skillName);
		Tooltip tooltip = new Tooltip(description);
		tooltip.setWrapText(true);
		tooltip.setMaxWidth(300);
		tooltip.setShowDelay(Duration.millis(200)); // 表示までの遅延を200msに設定
		tooltip.setFont(Font.font(14)); // フォントサイズを14pxに設定
		Tooltip.install(iconView, tooltip);

		return iconView;
	}

	/**
	 * アイテムアイコンを作成する
	 * 
	 * @param itemId アイテムID
	 * @return アイコンImageView
	 */
	private ImageView createItemIconView(String itemId) {
		Image icon = com.kh.tbrr.manager.IconHelper.loadItemIcon(itemId);
		if (icon == null) {
			return null;
		}

		ImageView iconView = new ImageView(icon);
		iconView.setFitWidth(32);
		iconView.setFitHeight(32);
		iconView.setPreserveRatio(true);

		// ツールチップでアイテムの詳細説明を表示
		String description = com.kh.tbrr.manager.IconHelper.getItemDescription(itemId);
		Tooltip tooltip = new Tooltip(description);
		tooltip.setWrapText(true);
		tooltip.setMaxWidth(300);
		tooltip.setShowDelay(Duration.millis(200)); // 表示までの遅延を200msに設定
		tooltip.setFont(Font.font(14)); // フォントサイズを14pxに設定
		Tooltip.install(iconView, tooltip);

		return iconView;
	}

	/**
	 * 状態異常アイコンを作成する
	 * 
	 * @param effectId 状態異常ID
	 * @param value    状態異常の値
	 * @return アイコンImageView
	 */
	private ImageView createStatusEffectIconView(String effectId, int value) {
		Image icon = com.kh.tbrr.manager.IconHelper.loadStatusEffectIcon(effectId);
		if (icon == null) {
			return null;
		}

		ImageView iconView = new ImageView(icon);
		iconView.setFitWidth(32);
		iconView.setFitHeight(32);
		iconView.setPreserveRatio(true);

		// ツールチップで状態異常の詳細説明と値を表示
		String description = com.kh.tbrr.manager.IconHelper.getStatusEffectDescription(effectId);
		String tooltipText = description + "\n現在値: " + value;
		Tooltip tooltip = new Tooltip(tooltipText);
		tooltip.setWrapText(true);
		tooltip.setMaxWidth(300);
		tooltip.setShowDelay(Duration.millis(200)); // 表示までの遅延を200msに設定
		tooltip.setFont(Font.font(14)); // フォントサイズを14pxに設定
		Tooltip.install(iconView, tooltip);

		return iconView;
	}

	/**
	 * 立ち絵を更新する
	 */
	private void updatePortrait(Player player) {
		this.currentPlayer = player;

		if (player.getPortraitFileName() != null && !player.getPortraitFileName().isEmpty()) {
			javafx.scene.image.Image portrait = loadPortraitWithCustomSupport(player.getPortraitFileName());
			if (portrait != null) {
				characterPortraitView.setImage(portrait);
			}
		}
	}

	/**
	 * 立ち絵の表情を変更する
	 * 
	 * @param expression 表情名（joy, angry, sad, など）
	 */
	public void changePortraitExpression(String expression) {
		if (currentPlayer != null && currentPlayer.getPortraitFileName() != null) {
			String fileName = currentPlayer.getPortraitFileName();
			javafx.scene.image.Image portrait;

			if (com.kh.tbrr.manager.ImageManager.isCustomPortrait(fileName)) {
				// カスタム立ち絵の表情差分
				String actualFileName = com.kh.tbrr.manager.ImageManager.stripCustomPrefix(fileName);
				portrait = imageManager.loadCustomPortraitExpression(actualFileName, expression);
			} else {
				// 内蔵立ち絵の表情差分
				portrait = imageManager.loadPortraitExpression(fileName, expression);
			}

			if (portrait != null) {
				characterPortraitView.setImage(portrait);
			}
		}
	}

	/**
	 * 立ち絵を基本表情に戻す
	 */
	public void resetPortraitExpression() {
		if (currentPlayer != null && currentPlayer.getPortraitFileName() != null) {
			javafx.scene.image.Image portrait = loadPortraitWithCustomSupport(currentPlayer.getPortraitFileName());
			if (portrait != null) {
				characterPortraitView.setImage(portrait);
			}
		}
	}

	/**
	 * カスタム立ち絵に対応した立ち絵読み込み
	 * custom: プレフィックスがある場合は外部ファイルから読み込む
	 */
	private javafx.scene.image.Image loadPortraitWithCustomSupport(String fileName) {
		if (com.kh.tbrr.manager.ImageManager.isCustomPortrait(fileName)) {
			// カスタム立ち絵
			String actualFileName = com.kh.tbrr.manager.ImageManager.stripCustomPrefix(fileName);
			return imageManager.loadCustomPortrait(actualFileName);
		} else {
			// 内蔵立ち絵
			return imageManager.loadPortrait(fileName);
		}
	}

	@Override
	public int showChoices(List<String> choices) {
		for (int i = 0; i < choices.size(); i++) {
			print((i + 1) + ". " + choices.get(i));
		}
		return getPlayerChoice(choices.size());
	}

	@Override
	public void showFloorInfo(int floorNumber, String terrainName) {
		Platform.runLater(() -> {
			if (floorNumber <= 0) {
				mapInfoLabel.setText(String.format("プロローグ | 現在の地形：%s", terrainName));
			} else {
				mapInfoLabel.setText(String.format("フロア%d | 現在の地形：%s", floorNumber, terrainName));
			}
		});
	}

	@Override
	public void showEventInfo(String eventTitle) {
		Platform.runLater(() -> {
			if (eventTitle != null && !eventTitle.isEmpty()) {
				eventInfoLabel.setText(eventTitle);
			} else {
				eventInfoLabel.setText("");
			}
		});
	}

	@Override
	public void showImage(String imageType, String imagePath) {
		if (developerMode != null && developerMode.isDebugVisible()) {
			print("[画像: " + imageType + " - " + imagePath + "]");
		}

		// 実際に画像を表示
		Platform.runLater(() -> {
			if ("background".equals(imageType)) {
				updateBackgroundImage(imagePath);
			} else if ("sub".equals(imageType)) {
				updateSubImage(imagePath);
			} else if ("enemy".equals(imageType)) {
				updateEnemyImage(imagePath);
			}
		});
	}

	/**
	 * 背景画像を更新
	 * 
	 * @param fileName 画像ファイル名
	 */
	public void updateBackgroundImage(String fileName) {
		if (fileName == null || fileName.isEmpty()) {
			eventImageView.setImage(null);
			return;
		}

		Platform.runLater(() -> {
			Image bgImage = imageManager.loadBackground(fileName);
			if (bgImage != null) {
				eventImageView.setImage(bgImage);
			} else {
				System.err.println("[JavaFXUI] 背景画像の読み込みに失敗: " + fileName);
			}
		});
	}

	/**
	 * サブウィンドウ画像を更新
	 * 
	 * @param fileName 画像ファイル名
	 */
	public void updateSubImage(String fileName) {
		if (fileName == null || fileName.isEmpty()) {
			if (subWindowImageView != null) {
				subWindowImageView.setImage(null);
			}
			return;
		}

		Platform.runLater(() -> {
			if (subWindowImageView != null) {
				Image subImage = imageManager.loadSubImage(fileName);
				if (subImage != null) {
					subWindowImageView.setImage(subImage);
				} else {
					System.err.println("[JavaFXUI] サブ画像の読み込みに失敗: " + fileName);
				}
			}
		});
	}

	/**
	 * 敵画像を更新
	 * 
	 * @param fileName 画像ファイル名
	 */
	public void updateEnemyImage(String fileName) {
		if (fileName == null || fileName.isEmpty()) {
			Platform.runLater(() -> {
				if (enemyImageView != null) {
					enemyImageView.setImage(null);
					enemyImageView.setVisible(false);
				}
			});
			return;
		}

		Platform.runLater(() -> {
			Image enemyImg = imageManager.loadEnemyImage(fileName);
			if (enemyImg != null) {
				enemyImageView.setImage(enemyImg);
				enemyImageView.setVisible(true);
			} else {
				System.err.println("[JavaFXUI] 敵画像の読み込みに失敗: " + fileName);
				enemyImageView.setVisible(false);
			}
		});
	}

	@Override
	public void printImportantLog(String message) {
		Platform.runLater(() -> {
			importantLogArea.appendText(message + "\n");
			importantLogArea.setScrollTop(Double.MAX_VALUE);
		});
	}

	/**
	 * メインメニューに戻るコールバックを設定
	 * 
	 * @param callback メインメニューに戻る際に実行されるRunnable
	 */
	private Runnable returnToMainMenuCallback;
	// 中断処理用コールバック
	private Runnable onSuspendGameCallback;
	// 死亡イベント中・引継ぎ中は false にして中断セーブを禁止する
	private boolean suspendSaveEnabled = true;

	public void setReturnToMainMenuCallback(Runnable callback) {
		this.returnToMainMenuCallback = callback;
	}

	public void setOnSuspendGameCallback(Runnable callback) {
		this.onSuspendGameCallback = callback;
	}

	@Override
	public void setSuspendSaveEnabled(boolean enabled) {
		this.suspendSaveEnabled = enabled;
	}

	/**
	 * コンフィグダイアログを表示
	 */
	private void showConfigDialog() {
		Platform.runLater(() -> {
			ConfigDialog dialog = new ConfigDialog(stage, returnToMainMenuCallback);
			// 中断コールバックを設定
			// プレイヤーが存在する（ゲーム開始後）かつ、死亡イベント中でない場合のみ有効
			if (currentPlayer != null && suspendSaveEnabled) {
				dialog.setOnSuspendGame(onSuspendGameCallback);
			} else {
				dialog.setOnSuspendGame(null);
			}
			dialog.show();
		});
	}

	/**
	 * ステータスダイアログを表示（カスタム Stage ベース）
	 * ゲームスレッドをブロックしないよう show() を使用する。
	 */
	private void showStatusDialog() {
		Platform.runLater(() -> {
			if (currentPlayer == null) {
				Alert alert = new Alert(Alert.AlertType.WARNING);
				alert.setTitle("警告");
				alert.setHeaderText(null);
				alert.setContentText("プレイヤー情報が読み込まれていません。");
				alert.showAndWait();
				return;
			}

			// 既に開いている場合は閉じてから開き直す
			if (currentStatusScreen != null && currentStatusScreen.isShowing()) {
				currentStatusScreen.close();
			}
			currentStatusScreen = new StatusScreen(currentPlayer);
			currentStatusScreen.show();
		});
	}

	private void showEquipmentPanel() {
		Platform.runLater(() -> {
			if (currentPlayer == null) {
				Alert alert = new Alert(Alert.AlertType.WARNING);
				alert.setTitle("警告");
				alert.setHeaderText(null);
				alert.setContentText("プレイヤー情報が読み込まれていません。");
				alert.showAndWait();
				return;
			}

			// サブウィンドウが「通常状態」かどうかを確認
			// 通常状態 = 空、または背景画像、または戦闘パネルのいずれか
			// それ以外（インタラクション実行中など）は装備を開けない
			boolean isDefaultState = subWindowBox.getChildren().isEmpty()
					|| subWindowBox.getChildren().contains(subWindowImageView)
					|| (battlePanelController != null
							&& subWindowBox.getChildren().contains(battlePanelController.getPanel()));

			if (!isDefaultState) {
				Alert alert = new Alert(Alert.AlertType.INFORMATION);
				alert.setTitle("装備");
				alert.setHeaderText(null);
				alert.setContentText("今は装備を開けません。");
				alert.showAndWait();
				return;
			}

			EquipmentPanel panel = new EquipmentPanel(
					currentPlayer,
					() -> {
						// 閉じる処理: 戦闘中なら戦闘パネルを復元、非戦闘中は背景画像に戻す
						subWindowBox.getChildren().clear();
						if (battlePanelController != null) {
							// 戦闘中：戦闘情報パネルを復元する
							subWindowBox.getChildren().add(battlePanelController.getPanel());
						} else {
							// 非戦闘中：背景画像（元のイラスト）に戻す
							subWindowBox.getChildren().add(subWindowImageView);
						}
					},
					() -> {
						// 装備変更時の処理: UIのステータス情報などを更新する
						printPlayerStatus(currentPlayer);
					});

			subWindowBox.getChildren().clear();
			subWindowBox.getChildren().add(panel);
		});
	}

	/**
	 * ドロップした装備品の割り当てUIを開く。
	 * ゲームスレッドを CountDownLatch でブロックし、プレイヤーが「決定して閉じる」を押すまで待機する。
	 * 未配置の場合はテキストエリアで「置いていきますか？」を問い、「いいえ」なら再度パネルを開く。
	 *
	 * @param item   入手した装備アイテム
	 * @param player プレイヤー
	 */
	public void showDropEquipmentPanel(com.kh.tbrr.data.models.Item item, Player player) {
		while (true) {
			CountDownLatch latch = new CountDownLatch(1);
			DropEquipmentPanel[] panelHolder = new DropEquipmentPanel[1];

			Platform.runLater(() -> {
				DropEquipmentPanel panel = new DropEquipmentPanel(
						player,
						item,
						() -> {
							// 「決定して閉じる」押下時：サブウィンドウを元に戻してラッチ解放
							subWindowBox.getChildren().clear();
							subWindowBox.getChildren().add(subWindowImageView);
							printPlayerStatus(player);
							latch.countDown();
						});
				panelHolder[0] = panel;
				subWindowBox.getChildren().clear();
				subWindowBox.getChildren().add(panel);
			});

			try {
				latch.await();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
			}

			// 配置済みなら終了
			DropEquipmentPanel panel = panelHolder[0];
			if (panel != null && panel.isPendingPlaced()) {
				printPlayerStatus(player);
				return;
			}

			// 未配置（置いていく or もう一度） → テキストで確認
			print("「" + item.getName() + "」を置いていきますか？");
			print("1. はい（このアイテムを破棄して次へ）");
			print("2. いいえ（装備画面に戻る）");
			int choice = getPlayerChoice(2, player);
			if (choice == 1) {
				// 破棄して終了
				return;
			}
			// choice == 2 → ループして再度パネルを開く
		}
	}

	// ========== 戦闘情報パネル（サブウィンドウ）==========

	/**
	 * 戦闘情報パネルをサブウィンドウに表示する。
	 * BattleManager から setBattleMode(true) の直後に呼ぶ。
	 */
	public void showBattlePanel() {
		battlePanelController = new BattlePanelController();
		Platform.runLater(() -> {
			if (subWindowBox != null) {
				javafx.scene.layout.VBox panel = battlePanelController.createPanel();
				subWindowBox.getChildren().clear();
				subWindowBox.getChildren().add(panel);
				battlePanelController.clearLog();
			}
		});
	}

	/**
	 * 戦闘情報パネルを非表示にし、背景画像に戻す。
	 * BattleManager から setBattleMode(false) の直後に呼ぶ。
	 */
	public void hideBattlePanel() {
		Platform.runLater(() -> {
			if (subWindowBox != null) {
				subWindowBox.getChildren().clear();
				subWindowBox.getChildren().add(subWindowImageView);
			}
		});
		battlePanelController = null;
	}

	/**
	 * 戦闘パネルの全情報を一括更新する。
	 * ターン開始時（コマンド入力前）に BattleManager から呼ぶ。
	 *
	 * @param turn        現在のターン数
	 * @param distance    現在の距離（0〜4）
	 * @param player      プレイヤーデータ
	 * @param enemy       敵データ
	 * @param playerConds プレイヤーの戦闘状態リスト
	 * @param enemyConds  敵の戦闘状態リスト
	 */
	public void updateBattlePanel(int turn, int distance,
			Player player, EnemyData enemy,
			List<BattleState.ActiveCombatCondition> playerConds,
			List<BattleState.ActiveCombatCondition> enemyConds,
            BattleManager.HitChanceDetails playerHitChance,
            BattleManager.HitChanceDetails enemyHitChance) {
		if (battlePanelController == null)
			return;
		battlePanelController.updateHeader(turn, distance);
		battlePanelController.updatePlayerStatus(player, playerConds);
		battlePanelController.updateEnemyStatus(enemy, enemyConds);
		battlePanelController.updateDistanceMap(distance, playerHitChance, enemyHitChance);
	}

	/**
	 * 戦闘パネルのログエリアに要約メッセージを1行追加する。
	 * BattleManager の命中・ミス・ダメージ時などに呼ぶ。
	 *
	 * @param message 表示する要約テキスト
	 */
	public void appendBattleLog(String message) {
		if (battlePanelController == null)
			return;
		battlePanelController.appendLog(message);
	}

	@Override
	public void close() {
		// 入力待機中のスレッドを解放
		if (inputLatch != null) {
			inputLatch.countDown();
		}

		// ステージを閉じる
		Platform.runLater(() -> {
			stage.close();
		});
	}

	// ========== インタラクション（ミニゲーム）用メソッド ==========

	@Override
	public Object getSubWindowPane() {
		// subWindowBoxをStackPaneでラップして返す
		// ミニゲーム表示用にサブウィンドウの子要素を操作可能にする
		return subWindowBox;
	}

	@Override
	public void setInteractionInputHandler(java.util.function.Consumer<String> handler) {
		this.interactionInputHandler = handler;
	}

	@Override
	public void updateAvailableStances(List<String> stanceNames) {
		Platform.runLater(() -> {
			if (stanceComboBox != null) {
				stanceComboBox.getItems().clear();
				stanceComboBox.getItems().add("なし");
				if (stanceNames != null) {
					stanceComboBox.getItems().addAll(stanceNames);
				}
				stanceComboBox.setValue("なし");
			}
		});
	}

	/**
	 * 戦闘コマンドのアビリティ選択欄をターン開始時の状態で作り直す。
	 * ゲームスレッドから呼ばれるため、FXスレッドでの反映完了を待ってから戻る（同期実行）。
	 */
	@Override
	public void updateBattleAbilityList(List<String> abilityNames, Set<String> usedNames) {
		if (javafx.application.Platform.isFxApplicationThread()) {
			applyBattleAbilityList(abilityNames, usedNames);
			return;
		}
		java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
		Platform.runLater(() -> {
			try {
				applyBattleAbilityList(abilityNames, usedNames);
			} finally {
				latch.countDown();
			}
		});
		try {
			latch.await();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** updateBattleAbilityList の実体（FXスレッド上で呼ぶこと） */
	private void applyBattleAbilityList(List<String> abilityNames, Set<String> usedNames) {
		if (specialComboBox == null) {
			return;
		}
		usedAbilityNames = new HashSet<>(usedNames);

		// 並び順：「なし」は常に先頭。設定が「一番下に送る」の場合は未使用→使用済みの順（いずれも所持順）
		List<String> ordered = new java.util.ArrayList<>();
		ordered.add("なし");
		if (ConfigManager.getInstance().getConfigData().isSortUsedAbilitiesToBottom()) {
			for (String name : abilityNames) {
				if (!usedAbilityNames.contains(name)) {
					ordered.add(name);
				}
			}
			for (String name : abilityNames) {
				if (usedAbilityNames.contains(name)) {
					ordered.add(name);
				}
			}
		} else {
			ordered.addAll(abilityNames);
		}

		// 再構築中の onAction / 選択ガードの誤発火を抑止し、リストは新しいインスタンスで差し替えてセルを完全に描き直す
		suppressSpecialAction = true;
		try {
			specialComboBox.setItems(javafx.collections.FXCollections.observableArrayList(ordered));
			specialComboBox.setValue("なし");
		} finally {
			suppressSpecialAction = false;
		}
		// 「なし」選択状態に合わせてアクション欄のロック残りを確実に解除する
		if (actionComboBox != null) {
			actionComboBox.setDisable(false);
		}
	}

	@Override
	public void updateFleeAvailability(boolean canFlee) {
		// ゲームスレッドから呼ばれるため、FXスレッドの完了を待ってから戻る（同期実行）
		if (javafx.application.Platform.isFxApplicationThread()) {
			// すでにFXスレッド上なら直接実行
			applyFleeAvailability(canFlee);
		} else {
			java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
			Platform.runLater(() -> {
				try {
					applyFleeAvailability(canFlee);
				} finally {
					latch.countDown();
				}
			});
			try {
				latch.await();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
	}

	/** updateFleeAvailability の実体（FXスレッド上で呼ぶこと） */
	private void applyFleeAvailability(boolean canFlee) {
		if (actionComboBox == null)
			return;
		// 「逃げる」が選択中のまま不可になった場合は「攻撃」に戻す
		if (!canFlee && "逃げる".equals(actionComboBox.getValue())) {
			actionComboBox.setValue("攻撃");
		}
		// リストを再構築
		String current = actionComboBox.getValue();
		actionComboBox.getItems().clear();
		actionComboBox.getItems().addAll("攻撃", "全力移動", "防御");
		if (canFlee) {
			actionComboBox.getItems().add("逃げる");
		}
		// 元の選択値を復元（除外されていなければ）
		if (actionComboBox.getItems().contains(current)) {
			actionComboBox.setValue(current);
		} else {
			actionComboBox.setValue("攻撃");
		}
	}

	/**
	 * サブウィンドウをミニゲーム用のStackPaneに変換
	 * 
	 * @return サブウィンドウ用のStackPane
	 */
	public javafx.scene.layout.StackPane getSubWindowAsStackPane() {
		if (subWindowBox == null)
			return null;

		// 既にStackPaneがあればそれを返す
		for (javafx.scene.Node child : subWindowBox.getChildren()) {
			if (child instanceof javafx.scene.layout.StackPane) {
				return (javafx.scene.layout.StackPane) child;
			}
		}

		// なければ作成して追加
		javafx.scene.layout.StackPane interactionPane = new javafx.scene.layout.StackPane();
		interactionPane.setPrefSize(450, 450);
		interactionPane.setMaxSize(450, 450);
		interactionPane.setMinSize(450, 450);
		subWindowBox.getChildren().clear();
		subWindowBox.getChildren().add(interactionPane);
		return interactionPane;
	}

	/**
	 * サブウィンドウを通常の画像表示モードに戻す
	 */
	public void restoreSubWindowToNormal() {
		Platform.runLater(() -> {
			if (subWindowBox != null) {
				subWindowBox.getChildren().clear();
				subWindowBox.getChildren().add(subWindowImageView);
			}
		});
	}

	// ========== ゾーン探索マップ表示 ==========

	/**
	 * サブウィンドウにゾーンマップを表示する。
	 * 背景画像の上にノードアイコン（クリック可能なボタン）を重ねて配置する。
	 *
	 * @param zone          ゾーン定義データ（背景画像・ノードリスト）
	 * @param onNodeClicked ノードがクリックされた際に呼ばれるコールバック
	 */
	@Override
	public void showZoneMap(com.kh.tbrr.data.models.ZoneData zone,
			java.util.function.Consumer<com.kh.tbrr.data.models.ZoneNode> onNodeClicked) {
		Platform.runLater(() -> {
			if (subWindowBox == null) return;

			// StackPane を作成してサブウィンドウにセット（背景+ノードを重ねるため）
			javafx.scene.layout.StackPane zonePane = new javafx.scene.layout.StackPane();
			zonePane.setPrefSize(450, 450);
			zonePane.setMaxSize(450, 450);
			zonePane.setMinSize(450, 450);

			// 背景画像
			ImageView bgView = new ImageView();
			bgView.setFitWidth(450);
			bgView.setFitHeight(450);
			bgView.setPreserveRatio(false);
			bgView.setSmooth(true);
			if (zone.getBackgroundImage() != null && !zone.getBackgroundImage().isEmpty()) {
				javafx.scene.image.Image bgImg = imageManager.loadZoneImage(zone.getBackgroundImage());
				if (bgImg != null) {
					bgView.setImage(bgImg);
				} else {
					System.err.println("[JavaFXUI] ゾーン背景画像の読み込みに失敗: " + zone.getBackgroundImage());
				}
			}
			zonePane.getChildren().add(bgView);

			// ノードアイコン（AnchorPaneで絶対座標に配置）
			javafx.scene.layout.AnchorPane nodeLayer = new javafx.scene.layout.AnchorPane();
			nodeLayer.setPrefSize(450, 450);
			nodeLayer.setMaxSize(450, 450);
			nodeLayer.setMinSize(450, 450);
			nodeLayer.setStyle("-fx-background-color: transparent;");

			if (zone.getNodes() != null) {
				for (com.kh.tbrr.data.models.ZoneNode node : zone.getNodes()) {
					// アイコン（円形ボタン）を作成
					Button nodeBtn = createZoneNodeButton(node);
					nodeBtn.setOnAction(e -> {
						if (onNodeClicked != null) {
							onNodeClicked.accept(node);
						}
					});

					// 座標はノードの中心が(x, y)になるよう半径分オフセット
					double radius = 20.0;
					javafx.scene.layout.AnchorPane.setLeftAnchor(nodeBtn, node.getX() - radius);
					javafx.scene.layout.AnchorPane.setTopAnchor(nodeBtn, node.getY() - radius);
					nodeLayer.getChildren().add(nodeBtn);
				}
			}

			zonePane.getChildren().add(nodeLayer);

			// サブウィンドウをゾーンマップに切り替え
			subWindowBox.getChildren().clear();
			subWindowBox.getChildren().add(zonePane);
		});
	}

	/**
	 * ゾーンノード用のボタンを生成する。
	 * iconType に応じて外観（色）を変える。
	 */
	private Button createZoneNodeButton(com.kh.tbrr.data.models.ZoneNode node) {
		Button btn = new Button();
		double size = 40.0;
		btn.setPrefSize(size, size);
		btn.setMinSize(size, size);
		btn.setMaxSize(size, size);

		// 画像ファイル名の決定
		String iconFileName = "icon_default.png";
		String iconType = node.getIconType() != null ? node.getIconType() : "default";
		switch (iconType) {
			case "person":
				iconFileName = "icon_person.png";
				break;
			case "door":
				iconFileName = "icon_door.png";
				break;
			case "danger":
				iconFileName = "icon_danger.png";
				break;
			default:
				iconFileName = "icon_default.png";
				break;
		}

		// 画像の読み込みと設定
		Image iconImg = imageManager.loadUiPartImage(iconFileName);
		if (iconImg != null) {
			ImageView iconView = new ImageView(iconImg);
			iconView.setFitWidth(size);
			iconView.setFitHeight(size);
			iconView.setPreserveRatio(true);
			iconView.setSmooth(true);
			btn.setGraphic(iconView);
			// ボタン自体の背景を透明化し、パディングを消す
			btn.setStyle("-fx-background-color: transparent; -fx-padding: 0; -fx-cursor: hand;");
			
			// ホバー時の拡大アニメーション（1.1倍）
			btn.setOnMouseEntered(e -> {
				iconView.setScaleX(1.1);
				iconView.setScaleY(1.1);
			});
			btn.setOnMouseExited(e -> {
				iconView.setScaleX(1.0);
				iconView.setScaleY(1.0);
			});
		} else {
			// 画像が読み込めなかった場合のフォールバック（従来のグレーの丸）
			btn.setStyle(
				"-fx-background-radius: 20;" +
				"-fx-background-color: #888888;" +
				"-fx-border-radius: 20;" +
				"-fx-border-color: #ffffff;" +
				"-fx-border-width: 2px;" +
				"-fx-cursor: hand;"
			);
		}

		// Tooltip でノード名を表示
		if (node.getDisplayName() != null && !node.getDisplayName().isEmpty()) {
			Tooltip tooltip = new Tooltip(node.getDisplayName());
			tooltip.setStyle("-fx-font-size: 13px;");
			tooltip.setShowDelay(javafx.util.Duration.millis(300));
			Tooltip.install(btn, tooltip);
		}

		return btn;
	}

	/**
	 * ゾーンマップをサブウィンドウから消去し、通常の画像表示モードに戻す。
	 */
	@Override
	public void clearZoneMap() {
		Platform.runLater(() -> {
			if (subWindowBox != null) {
				subWindowBox.getChildren().clear();
				subWindowBox.getChildren().add(subWindowImageView);
				System.out.println("[JavaFXUI] ゾーンマップをクリアしました。");
			}
		});
	}

	/**
	 * TextAreaのテキスト部分のクリックイベントを消費し、
	 * キャレット移動による意図しないスクロールを防止します。
	 */
	private void disableTextClickSelection(TextArea textArea) {
		// マウス操作（クリック、ドラッグ等）を完全に無効化する共通フィルター
		javafx.event.EventHandler<javafx.scene.input.MouseEvent> filter = event -> {
			javafx.scene.Node target = (javafx.scene.Node) event.getTarget();
			boolean isScrollBar = false;
			while (target != null) {
				if (target instanceof javafx.scene.control.ScrollBar) {
					isScrollBar = true;
					break;
				}
				target = target.getParent();
			}
			if (!isScrollBar) {
				// スクロールバー以外のマウス操作イベントを完全に握りつぶす
				event.consume();
				// 押し込んだ瞬間だけ、入力フィールドにフォーカスを戻す
				if (event.getEventType() == javafx.scene.input.MouseEvent.MOUSE_PRESSED) {
					if (inputField != null) {
						inputField.requestFocus();
					}
				}
			}
		};

		// 以前は PRESSED だけを無効化していたため、ダブルクリック時の DRAGGED や CLICKED がすり抜けてバグを起こしていました。
		// 関連する全てのマウスイベントを遮断することで、完全に封殺します。
		textArea.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, filter);
		textArea.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_RELEASED, filter);
		textArea.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_CLICKED, filter);
		textArea.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_DRAGGED, filter);
	}

	/**
	 * 引継ぎ選択画面を表示する（JavaFX版の実装）。
	 * ゲームスレッドから呼び出され、CarryoverScreen を起動して
	 * プレイヤーの選択が完了するまでブロックする。
	 *
	 * @param player     対象プレイヤー
	 * @param onComplete 完了コールバック
	 */
	@Override
	public void requestCarryoverSelection(Player player, Runnable onComplete) {
		CarryoverScreen carryoverScreen = new CarryoverScreen(stage);
		
		// 1. 引継ぎ画面を開き、プレイヤーが選択して確定するまで待機（内部でlatch.awaitしている）
		carryoverScreen.requestCarryover(player, null);

		// 2. 選択が終わったら、元のゲーム画面（gameScene）に戻す
		java.util.concurrent.CountDownLatch sceneLatch = new java.util.concurrent.CountDownLatch(1);
		Platform.runLater(() -> {
			if (gameScene != null) {
				stage.setScene(gameScene);
				stage.setTitle("T.B.R.R.");
			}
			sceneLatch.countDown();
		});

		// 3. 画面の復帰が完了するまでゲームスレッドを待機させる
		try {
			sceneLatch.await();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}

		// 4. 画面が完全にゲーム画面に戻った状態で、コールバック（waitForEnter等）を実行する
		if (onComplete != null) {
			onComplete.run();
		}
	}
}