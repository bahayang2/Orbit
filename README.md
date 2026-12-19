# 星環注音 TV 1.4

Android 8.0 以上的離線輸入法，套件名稱為 tw.local.orbitime。已在 Android 11 當貝 MAX1 實測。安裝後開啟「星環注音 TV」，從「啟用鍵盤」允許輸入法，再用「切換輸入法」選擇星環注音 TV。在試打欄按 OK 開啟鍵盤。「鍵盤設定」中的高度、字體大小、焦點顏色、按鍵間距和深淺色會在下次開啟鍵盤時生效。

鍵盤高度調整為 1.1 版的 75%。數字區的小數點和減號在所有模式都使用半形字元。

## 遙控器

- 影音詞可直接打每字首音，也可和完整音節混打。例如 ㄓㄐㄌ、ㄓㄡㄐㄌ 都能找到「周杰倫」，ㄍㄇㄓㄖ 找「鬼滅之刃」。不需切換模式，沒有輸入聲調也能查。簡拼只提供候選，不會當成完整讀音自動送字。一般詞仍可用原本的全拼與前綴預測。
- 選詞後先顯示整詞聯想，例如「周杰倫」接「演唱會」、「棒球」接「直播」，沒有配對則依末字聯想。聯想列可長按 OK 展開。
- 選錯注音詞時，下排的「選字」會暫時變為「重選」。按下即可撤回剛送出的詞並展開原讀音的候選。自動斷詞後立即重選，選完會接回下一個注音。僅保留最近一次，移動游標、刪字、繼續輸入或離開欄位後失效。密碼欄及無法核對游標和文字的 App 不提供重選。
- 長按遙控器返回鍵約半秒，原地刪除一個注音或一個字，按住不會連刪。連續刪除請用鍵盤上的 ⌫。

- 注音、英文及符號模式的右方固定顯示數字鍵，從上至下為 123、456、789 和「. 0 -」。從左側第一鍵向左可以直接到右方數字區。

- 用方向鍵移動藍色焦點，短按 OK 輸入。每一列的最左和最右可以互通，最上和最下也能循環。
- 注音使用大千排列。連續輸入 ㄓㄨㄥㄨㄣ，選空白鍵可輸入「中文」。聲調可以省略。多字詞會比對已輸入的聲調。無效的注音鍵會變暗，方向鍵會自動略過，可在設定中關閉。完整讀音後若新按的注音無法接續、但能另起一音，會送出符合完整讀音的首選。例如 ㄓㄨㄥㄨㄣ 接 ㄇ 會送出「中文」並保留 ㄇ。只有預測詞時不會自動送字。ㄅㄚˋ 和 ㄇㄚ 的預設首選為「爸」和「媽」，個人選字偏好優先。
- 候選列有字時，長按 OK 約半秒，或按畫面上的「選字」。展開後每頁最多顯示 24 個候選字，使用方向鍵選擇，跨過頁尾會自動換頁，短按 OK 確定。支援實體 Page Up、Page Down 或頻道加減鍵翻頁。
- 選下方地球鍵切換英文與注音。沒有候選字時也能長按 OK 切換。英文 ⇧ 按一次大寫一字、再按一次鎖定、第三次解除。英文支援離線單字、常用 App、網址和電子郵件後綴。輸入 . 或 @ 可選擇後綴。
- 「符號」進入標點與符號，返回鍵離開符號頁。⌫ 短按刪除一字，長按會加速刪除。長按左右方向鍵會加速移動。焦點停在空白鍵時長按 OK 可切換語言，切回時會回到先前的按鍵。先選畫面上的 ← 或 → 再按 OK 可移動文字游標。
- 返回鍵會先取消注音組字或離開候選列，再按一次收起鍵盤。右下角執行目前欄位的搜尋、完成、換行等動作。
- 英文退格後會依剩下的字首更新建議，例如 `yout` 刪除 `t` 再輸入 `t`，仍能補全為 YouTube。
- Google Play 搜尋文字在鍵盤上方暫存，按「搜尋」時送出。輸入欄拒收文字時會保留草稿和游標，可再次按「搜尋」。離開欄位會清除尚未送出的文字。Google 帳戶驗證問題會影響搜尋結果。
- Android TV 自行繪製且不調用系統輸入法的 App 無法使用本鍵盤。密碼欄停用英文建議與聯想詞。鍵盤不需要連網、不要求麥克風，個人排序只在本機保存選字次數，可從鍵盤設定關閉或清除。不記錄整段輸入內容。

## Build

PowerShell 7，JDK 17，Android SDK Platform 30 及 Build Tools 34.0.0。設定 JAVA_HOME 與 ANDROID_HOME。執行 ./build.ps1 產生未簽署的 build/aligned.apk。若提供 ORBIT_KEY 金鑰庫路徑和 ORBIT_PASS 環境變數，會另外簽署 build/OrbitTV.apk。原始碼不附私人簽署金鑰。使用不同金鑰時需先切換至其他鍵盤，再移除舊版後安裝。

    javac -encoding UTF-8 -d build/tests src/Media.java src/Words.java src/English.java tests/TestWords.java
    java -cp build/tests tw.local.orbitime.TestWords

另可在專案根目錄使用 Gradle 7.5、JDK 11 與 Android SDK 30 跑 Android 11 的 Robolectric 整合測試，不需要安裝 APK：

    gradle -p tests --project-cache-dir build/gradle -Pandroid.useAndroidX=true testDebugUnitTest

## 詞庫

影音詞庫在 `asset/music.txt`、`anime.txt`、`cinema.txt`、`tv.txt`，每行為「分類 詞語 各字讀音」，以空格分隔，讀音保留聲調與音節邊界。`continuations.txt` 以詞語或 `@分類` 指定後續詞，整詞優先；`endings.txt` 補充後綴讀音，供整串搜尋詞全拼或簡拼。MV 可從聯想列直接輸入。這些資料隨 APK 提供，不依賴網路，重建基礎詞庫時不必改動。

asset/words.txt 已預先產生，建置不需下載。字詞資料來自 [小麥注音](https://github.com/openvanilla/McBopomofo/tree/master/Source/Data) 的 BPMFBase.txt、BPMFMappings.txt 及 phrase.occ。授權聲明見 asset/McBopomofo-LICENSE.txt。若需用上游最新資料重新產生，執行 python tools/dictionary.py。上游變更可能改變排序。

英文單字來源為 [SCOWL 詞表](https://github.com/hiroshiyui/GuilelessBopomofo/tree/5.3.6/app/src/main/assets/english)，授權聲明見 asset/SCOWL-COPYRIGHT.txt。
