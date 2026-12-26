# 星環注音 TV（Orbit）

用 Android TV 遙控器打注音、找影片。輸入 `ㄓㄐㄌ` 就能從候選列選出「周杰倫」，不必逐字拼完。想輸入一整段文字，也可以在手機上打好再傳到電視。

注音、英文、數字和符號都能離線輸入，不需要帳號、手機或麥克風。只支援會叫用 Android 系統輸入法的 App。

## 該安裝哪一個 APK？

兩款 App 都需要 Android 8.0 以上。請使用已簽署的 APK，或依照[建置說明](#build)自行產生。

| 想做的事 | 安裝位置 | 安裝檔 |
| --- | --- | --- |
| 用遙控器打字 | 電視或電視盒 | `OrbitTV-<版本>.apk` |
| 用手機傳文字到電視 | 手機，搭配同版本的電視端 | `OrbitPhone-<版本>.apk` |
| 在手機上直接使用注音鍵盤 | 手機，安裝後啟用輸入法 | `OrbitTV-<版本>.apk` |

`OrbitPhone` 是電視的配套 App，不是手機輸入法。`OrbitTV` 安裝在觸控手機上會自動切換成[觸控版面](docs/keyboard.md#觸控版面)。

## 第一次用遙控器打字

1. 在電視開啟「星環注音 TV」，選「啟用鍵盤」，在系統設定中允許星環注音 TV。
2. 回到首頁，選「切換輸入法」→「星環注音 TV」。若已是預設輸入法，這兩個選項會收在「其他輸入法設定」。
3. 選「試打鍵盤」。用方向鍵移動焦點，每選一個注音就按一次 **OK**，依序輸入 `ㄓㄐㄌ`。
4. 長按 **OK** 展開候選列，選「周杰倫」再按 **OK**。試打欄出現這三個字就完成了。

## 電視版實體鍵盤

在文字欄用 Android 辨識為字母鍵盤的 USB 或藍牙鍵盤打字時，畫面只保留組字和候選列。收起鍵盤後直接打字即可重新叫出；改按遙控器方向鍵會回到完整鍵盤。單按 Shift 切換中英文，按住 Shift 搭配其他鍵則輸入大寫或符號。

- 中文使用標準大千鍵位，例如 `S U 3`（ㄋㄧˇ，依序按小寫鍵）或 `C L 3`（ㄏㄠˇ）。組字時數字列仍是注音鍵；要輸入數字可用獨立數字鍵盤或切到英文。
- 有注音候選時，Enter 直接選取第一個。空白進入選字，再按候選編號 `1`–`6`、空白或 Enter 確認。左右選字、上下或 Page Up／Page Down 翻頁；Backspace 刪除一個注音、Esc 取消組字。
- 英文直接輸入，空白照常分詞。按 ↓ 進入建議列，再用數字或 Enter 選字。密碼欄不顯示文字建議。

## 遙控器

| 要做什麼 | 操作 |
| --- | --- |
| 找片名 | 輸入每個字的首音，例如 `ㄍㄇㄓㄖ` 找「鬼滅之刃」。也可以混用完整音節和首音。 |
| 選字或改選 | 有候選字時長按 **OK**，或選「選字」。剛選錯詞時，按「重選」可回到原本的候選列。 |
| 切換中英文 | 選地球鍵。英文模式下按一次 ⇧ 只大寫下一個字母，按兩次鎖定大寫。 |
| 刪字或取消 | 長按返回鍵刪一個注音或字，長按 ⌫ 連續刪除。短按返回鍵先取消組字或退出候選列。 |
| 插入常用字串 | 短按「常用」選取已存文字，長按可新增或編輯。 |

在「鍵盤設定」可預覽高度、字體、按鍵間距、焦點顏色與深淺色。更多操作見[鍵盤與選字指南](docs/keyboard.md)。

## 手機輸入（預設關閉）

1. 將手機和電視連到同一個允許裝置互連的可信任區域網路。電視首頁選「手機輸入」。
2. 在手機開啟「星環手機輸入」，點「掃描 QR Code」並允許相機。掃描電視上的一次性配對碼，請勿分享。
3. 在電視開啟試打欄，等手機顯示鍵盤就緒。輸入草稿，核對電視名稱與欄位後再傳送。Google Play 搜尋還要在電視按「搜尋」。

可同時配對多支手機，也可從手機切換電視。傳送草稿只會輸入文字；要把常用字串存到其他電視，請另用[常用字串清單傳送與取回](docs/keyboard.md#常用字串)，不會自動雙向同步。

請勿傳送密碼或將連接埠開放到網際網路。手機遺失時，請在電視解除該手機的配對。詳見[裝置管理、編輯文字與連線排查](docs/phone.md)。

## 語音輸入（選用）

語音輸入需要相容的麥克風、服務設定檔和 API 金鑰。錄音會送到指定的辨識服務；啟用潤稿時，文字與提示詞也會送到潤稿服務。請先確認服務位址可信。不同遙控器的送出方式不同，請依畫面提示操作。

[匯入語音設定、選擇模式與診斷麥克風](docs/voice.md)

<a id="build"></a>

## 從原始碼建置

Windows 需準備 PowerShell 7.3 以上、JDK 17、Android SDK Platform 30 和 Build Tools 36.0.0。設定 `JAVA_HOME` 與 `ANDROID_HOME`，在專案根目錄執行需要的指令：

| 目標 | 指令 | 已簽署的產物 |
| --- | --- | --- |
| 星環注音 TV | `./build.ps1` | `build/OrbitTV-<版本>.apk` |
| 星環手機輸入 | `./mobile-app/build.ps1` 或 `bash mobile-app/build.sh` | `mobile-app/build/OrbitPhone-<版本>.apk` |

預設只產生 `-unsigned.apk`，不能直接安裝。若要由腳本簽署並驗證，請先設定 `ORBIT_KEY`（金鑰庫路徑）和 `ORBIT_PASS`（密碼）。專案不附私人金鑰，更新既有安裝必須使用原簽章。

即使只建置電視端，也要保留 `mobile-app/` 的共用原始碼、函式庫和授權檔。檔名版本取自各自的 `AndroidManifest.xml`；發版時兩端須同步遞增 `versionName` 和 `versionCode`。

### 執行詞庫測試

在專案根目錄執行，不需要 Android 裝置：

```sh
javac -encoding UTF-8 -d build/tests src/Media.java src/Words.java src/English.java tests/TestWords.java
java -cp build/tests tw.local.orbitime.TestWords
```

若另有 `tests/ime/` 測試原始碼，可用 Gradle 7.5、JDK 11 與 Android SDK 30 執行 Robolectric 整合測試：`gradle -p tests --project-cache-dir build/gradle -Pandroid.useAndroidX=true testDebugUnitTest`。

## 詞庫

詞庫已隨專案提供，建置時不必下載。

- **注音**：[小麥注音](https://github.com/openvanilla/McBopomofo/tree/master/Source/Data) 的 `BPMFBase.txt`、`BPMFMappings.txt` 和 `phrase.occ`。可用 `python tools/dictionary.py` 重建 `asset/words.txt`，上游變更可能影響排序。[授權聲明](asset/McBopomofo-LICENSE.txt)
- **影音**：`asset/` 下的 `music.txt`、`anime.txt`、`cinema.txt` 和 `tv.txt` 每行記錄分類、詞語與各字讀音。`continuations.txt` 指定聯想詞，`endings.txt` 補充後綴讀音。
- **英文**：[SCOWL 詞表](https://github.com/hiroshiyui/GuilelessBopomofo/tree/5.3.6/app/src/main/assets/english) · [授權聲明](asset/SCOWL-COPYRIGHT.txt)

兩端使用 ZXing Core 3.5.4 處理 QR Code。[Apache 2.0 授權](mobile-app/notices/ZXing-Apache-2.0.txt)
