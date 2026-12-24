# Orbit 改善與驗證紀錄

## 起點：25.5（246）

基準為未提交的 25.5 工作樹，不是 `455b44a` 的 25.3。雙端版本一致。保留本機測試，不隨提交交付。

| 基準檢查 | 結果 |
|---|---|
| `tests` 的 Gradle `testDebugUnitTest` | 128 通過、0 失敗、0 跳過。含手機配對、重連、鍵盤、音訊、隱私與 UI。 |
| `RemoteBenchmark` | 100/100 詞，780 次移動、360 次確認，共 1,140 次操作。這不是耗時測量。 |
| `TestWords`、`MediaChecks` | 主機執行成功 |
| `test_export_orbit_voice.py` | 提供 API 30、JSON JAR 後 7/7 通過 |

## 續接方式

只計入有原因、實作差異、可重現驗證與回歸結果的獨立改善。測試數、版本調整、重跑、重新打包不計數。以最後一筆已驗證編號續接，每 50 項比較基準並記錄風險。實機有別於模擬器；不可把合成音訊視為實機人聲。

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 001 | 音源斷線保護：零位元讀取跳過裝置比對 | `SpeechInput` 在已連線後每次讀取都核對路由 | `lostRouteOnEmptyReadCannotResumeAndUpload` 修正前誤送一次，修正後零次 |
| 002 | 校準過的短脈衝在本機測試被當成放開 | `VoiceSetup` 統一套用單次模式並保留長按重新校準 | `calibratedPulseIgnoresSyntheticUpDuringLocalTest` 由提前結束變為繼續測音 |
| 003 | 系統搜尋結束後 OK 仍被診斷攔截 | `VoiceSetup` 僅在單次錄音工作中攔截 | `stoppedSearchDoesNotStealOkFromSystemMicButton` 確認按鈕有焦點且能開始新測音 |
| 004 | 未綁定鍵顯示上次系統搜尋狀態 | `VoiceSetup` 重置診斷狀態再顯示新鍵 | `unboundKeyReplacesFinishedSearchStatus` 確認 F8 與兩個邊緣都顯示，未錄音 |

001–004 回歸：`testDebugUnitTest` 132/132，100 詞仍 1,140 次。一次縮小範圍的測試在建立多個完整詞庫時耗盡測試 JVM heap，已僅提高測試 worker 上限至 1,536 MiB，未調整 APK 執行記憶體。OK 案例需先讓模擬按鈕取得焦點，現有明確的焦點斷言。

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 005 | 欄位重啟：文字轉數字時殘留注音 | `OrbitIME` 比較輸入類型和版面，忽略無關多行旗標 | `restartReevaluatesLayoutButNotUnrelatedFlags` 原先殘留 ㄓㄨ，現已清除 |
| 006 | 不同編輯器繼承舊草稿 | `OrbitIME` 記住欄位 ID 與套件快照 | `restartedDifferentEditorNeverInheritsPlayDraft`、`sameFieldIdInDifferentAppCannotInheritReading` |
| 007 | 已關閉學習時忽略新增隱私旗標 | `OrbitIME` 獨立比較私人欄位政策 | `noLearningBoundaryStillResetsWhenLearningAlreadyDisabled` 由殘留 ㄓㄨ 改為清空 |
| 008 | 網頁信箱不像一般信箱預設英文 | `OrbitIME` 統一信箱輸入模式 | `webEmailStartsWithLatinAndNormalTextRestoresPreference` 切回一般文字仍依使用者設定 |

005–008 回歸：鍵盤、觸控、手機輸入、語音回填 77/77 通過。

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 009 | 手機語音期間仍能退格或移動 TV 游標 | 手機 `Home.refresh` 在語音工作期間停用編輯按鈕 | `voiceCaptureCannotTriggerRemoteDeleteOrMovement` 取消後按鈕恢復 |
| 010 | 已送達提示套用到新草稿 | 手機 `Home` 追蹤送達時的修訂編號 | `disconnectedPhoneDoesNotClaimPreviousDeliveryWhenDraftChanges` 斷線後新文字保留且不誤報 |
| 011 | 重連訊息允許未知狀態取代本機狀態 | `Link.state` 對持續連線沿用初始連線檢查 | `unexpectedStateCannotReachPhoneAsLocalConnectionStatus` 本機回環測試拒絕異常狀態 |

009–011 修正前 3/3 失敗，修正後重連、手機 UI、手機輸入、語音回填 53/53 通過。

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 012 | 注音每次查詢重建候選集合 | `Words.search` 一般路徑沿用有序集合，合併前記住精確數 | 1,472 組輸出 SHA-256 相同 `b98f67c5…`；配置量中位數 6,425,544 → 5,199,984 B |
| 013 | 英文熱門三字母字首重複比對、配置暫存清單 | `English.suggest` 直接取已排序前三字母桶的前 48 筆 | 102,141 組輸出 SHA-256 相同 `85b883e3…`；配置量中位數 6,696,000 → 3,576,000 B |

012–013：`TestWords` 和 `MediaChecks` 通過。`AllocationProbe` 在主機 JDK 17、512 MiB、兩次預熱後各測三次；是整批執行緒配置量，不是 Android 峰值記憶體。注音耗時中位數 39,995 → 40,768 µs，英文 7,459 → 1,448 µs；不推論實機延遲。無學習紀錄排序兩次都是 0 B，未改。

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 014 | TV 繪圖反覆建立 Path 和 RectF | `Board` 每個鍵盤共用圖示與繪製暫存，不共用按鍵命中區 | API 34 模擬器實際試打「的1qw」、移動焦點、清空、切回中文。視覺與操作正常；未量測幀率 |
| 015 | 診斷與逾時提示誤導單次觸發者長按 | `VoiceSetup`、`SpeechInput` 依操作模式分開說明 | 模擬器診斷頁已核對；`searchTimeoutDoesNotTellUserToHoldAPulseKey` 驗證逾時不送出並提示短按 |

### 25.6（247）檢查點：15 / 1,000

`testDebugUnitTest` 全套 140/140、搜尋 100/100、共 1,140 次。之後另加一個逾時提示測試，單跑 `TvRoutingTest` 17/17。主機詞庫及媒體測試通過，設定匯出整合命令退出 0。雙端版本檔驗簽通過，TV API 34 與手機 API 36 模擬器覆蓋安裝成功，APK SHA-256 對應 `a9cb4bd3…`、`d0608b0b…`。已還原 Gboard、麥克風權限及搜尋候選。TV 模擬器拒絕 shell 強制啟用元件，未繞過；單次逾時結果是合成測試，不是實機錄音。

MAX1 序號、型號和預設輸入法核對通過，仍為 25.3。未部署到實體電視，未驗證 25.6 真實 UR02、MAX1 收音與真人轉寫。未提交。下次從 016 開始；檢查配對清單損壞、重複識別碼與多目標保存的行為。

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 016 | 損壞清單中重複 ID 可使解除一次刪掉兩筆 | `PairStore.entries` 遇重複識別碼拒絕寫入，保留原清單 | `duplicatePairIdCannotDeleteOrRenameBothTargets` 修正前刪除成功，修正後原始清單不變 |
| 017 | 作用中偏好型態損壞導致崩潰，失效的 ID 又可能連到錯誤電視 | `PairStore.active` 與手機 `Home` 改為重選，不預先勾選第一台 | `damagedActiveIdDoesNotCrashOrSilentlyChooseAnotherTv`，兩種損壞狀態及重新選擇正常 |

016–017：兩例修正前失敗，修正後 37/37 回歸通過，含 `legacyPairMigrationPreservesBytesAndIdentity` 舊版單筆配對遷移測試。

### 25.7（248）檢查點：17 / 1,000（1.7%）

`testDebugUnitTest` 退出 0，144 通過、0 跳過、0 失敗。100 詞完整輸入為 780 次移動、360 次確認。`git diff --check` 通過。雙端 `apksigner verify --print-certs` 通過。模擬器 API 34 TV 與 API 36 手機均由 25.6 原地升級，首頁標題顯示 v25.7，Gboard 不變。安裝檔 SHA-256 對比：

- `build/OrbitTV-25.7.apk`：`df03f206a44daa48a004efe195ad052e78801c77fd645b035f91da0acc405578`
- `mobile-app/build/OrbitPhone-25.7.apk`：`d48369bceeeae2fc0008f812d56e89a4d199e8eecf7529cafea71495722eda0d`

尚未達第一個 50 項里程碑。後續從 018 起，只計具體重現或量測的改善，不把正常案例的重測計入。真實相機掃碼、實體遙控器收音、長時間網路漫遊與不同螢幕字級仍須另外驗證。

SK1 已由 25.5 覆蓋安裝 25.7，實機 SHA-256 與電視版相符，預設 OrbitIME、Sk1Voice、麥克風權限保留。待機時未驗證重新綁定與真人收音。

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 018 | 診斷錄音按鈕在同批移動滑出又返回後仍錄音 | `VoiceSetup` 與手機 `Home` 共用完整軌跡檢查 | `batchedExitCancelsDiagnostic` 由仍錄音變成停止且不保持按下 |
| 019 | 鍵盤只判斷最後座標，漏掉離開按鍵範圍 | `Board.stayedNear` 保留 10% 容差並核對歷史座標 | `batchedExitCancelsVoiceKey` 送辨識呼叫 1 → 0，`batchedExitDoesNotTypeAfterReentry` 誤輸入 ㄅ → 空白，下一次正常點擊仍成功 |

### 25.8（249）檢查點：19 / 1,000

`testDebugUnitTest` 退出 0，147/147 通過，0 跳過。100/100 詞、780 次移動、360 次確認，與基準一致。雙端簽章與 25.7 相同，TV API 34 和手機 API 36 模擬器原地升級，首頁均顯示 v25.8、安裝檔雜湊相符、預設 Gboard 不變。手勢由 Robolectric 合成，未在實機錄音或部署 25.8。

- `build/OrbitTV-25.8.apk`：`0e7d16e9d47925cffe3f851cad5498dd97e44746825adf832ef045efca356720`
- `mobile-app/build/OrbitPhone-25.8.apk`：`55451bd47b1278833fe97e8f61a91fb9d9feb5a0f050b96ef756aa8b059a7a77`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 020 | 手指尚未放開時換頁，會把原格子索引套到新頁 | `Board.cancelCandidateTouch` 在選字換頁、展開或移動焦點時取消原手勢 | `pageChangeDoesNotCommitNewGridCell`、`pageChangeDoesNotCommitNewStripCandidate` 原誤送「液」「醫」，現不送字且下一次正常點擊可送字。47/47、100 詞 1,140 次。MAX1 唯讀核對 25.3 |
| 021 | 候選格與滑頁手勢只看合併移動的最後座標 | `Board` 逐點核對跨格和垂直偏移，取消越界手勢 | `batchedGridDetourCannotCommit` 不再誤輸入「一」，`batchedVerticalDetourCannotFlip` 不再跳到第 2 頁 |
| 022 | 換欄後上個欄位的手勢仍能翻頁 | `Board.reset` 清除選字手勢 | `previousFieldSwipeCannotFlipNewField` 原本頁索引 1，現維持 0 |
| 023 | 按 OK 提前結束後放開麥克風鍵，可能跳過潤稿 | `OrbitIME` 只有明確點擊或確認才選原文，放開不切換 | `lateReleaseDoesNotSkipPolishing` 修正前自動選原文；修正後保留潤稿，`explicitTouchStillChoosesOriginal` 再點仍能選原文 |

### 25.9（250）檢查點：23 / 1,000

`testDebugUnitTest` 退出 0，154/154 通過，無跳過。100/100 詞共 1,140 次操作。TV API 34、手機 API 36 模擬器升級成功，雙端簽章、首頁版本和安裝檔雜湊已核對，預設 Gboard 不變。語音使用替身，未在實機試講或部署此版。

- `build/OrbitTV-25.9.apk`：`79878779922ead86e97140a33bff01c641ffc8862fa675dfd866fb497ae46f35`
- `mobile-app/build/OrbitPhone-25.9.apk`：`cd7f9d150ec02f3e2478629f57f23d9089d78e96b1a6f96ab80df24fbb458128`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 024 | 手機草稿改動取消錄音後，舊觸控放開仍能送出後來由無障礙操作啟動的錄音 | 手機 `Home.refresh` 解除已結束的按住狀態 | `cancelledHoldCannotEndLaterAccessibleRecording` 修正前新錄音遭停止，現保留至明確點擊 |
| 025 | 舊送達標記會蓋掉最新警告，送出中改過草稿又可能一直顯示已接收 | 手機 `Home` 只清除當前仍顯示的送達訊息，包含送出期間編輯的情形 | `newDraftCannotHideLaterUncertainDelivery`、`editingAgainClearsInFlightSuccess` 修正前失敗，現保留未確認警告與新草稿。手機 UI、連線、語音與回填共 60/60 |
| 026 | TV 開始錄音時未主動通知手機停用送出 | `OrbitIME` 在開始及按鍵中斷即時更新，手機 `Home` 提示包含語音 | `tvRecordingPushesBusyAndReady` 修正前 PONG 後等不到 BUSY，現一般取消與實體鍵中斷均完成 BUSY → READY |

### 26.0（251）檢查點：26 / 1,000

`testDebugUnitTest` 退出 0，158/158 通過，無跳過。百詞全數通過，780 次移動、360 次確認。TV API 34、手機 API 36 模擬器覆蓋安裝成功，簽章相同，首頁均顯示 v26.0，Gboard 不變。第 026 項為本機 socket 搭配合成錄音，未驗證實機跨裝置網路。

- `build/OrbitTV-26.0.apk`：`5eac7e0608808c53583afd436e87506a2e68f2ab319504d4b6d8a3c505887620`
- `mobile-app/build/OrbitPhone-26.0.apk`：`1ba0d5439b15432e32d35ceac7ea6a3f7445f42249d66bd96351d9875309f865`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 027 | TV 配對值型態錯誤使鍵盤啟動崩潰 | `PairStore.load` 在既有錯誤處理範圍內讀偏好 | `damagedTvPairDoesNotDisableLocalKeyboard` 原 ClassCastException，現可輸入 1、保留原資料、配對頁顯示無法讀取 |
| 028 | 樣式或語音鍵偏好型態損壞使設定和鍵盤無法使用 | `Customize`、`OrbitIME`、`RemoteVoiceKey` 只對損壞項採預設，學習異常時關閉、自訂綁定異常時不用 | `malformedStyleDoesNotBlockKeyboardOrEnableLearning`、`malformedVoiceBindingsDoNotBreakKeyboard` 原均拋例外，現可用設定頁單獨修復。鍵盤、語音、手機回歸 60/60，MAX1 唯讀核對 25.3 |
| 029 | 次數已滿時重選仍扣一次 | `OrbitIME.remember` 回報是否確實增加，只撤銷實際增加的次數 | `reselectOnlyUndoesAnActualIncrement` 9,999 原錯扣至 9,998，現保持；9,998 正常加一後可退回 |
| 030 | 單筆異常學習值令候選排序崩潰 | `OrbitIME` 讀取、回退和 512 筆滿額淘汰皆略過異常值 | `damagedLearningEntryDoesNotBlockSelection` 原排序拋例外，現可輸入五百、重選伍佰，保留異常值及有效高頻紀錄 |

### 26.1（252）檢查點：30 / 1,000

`testDebugUnitTest` 退出 0，163/163 通過，無跳過。100 詞共 1,140 次，無退化。雙端原簽章、模擬器首頁和安裝檔雜湊均相符。MAX1 身分核對通過，25.3，未改動。異常資料只在測試環境模擬。

- `build/OrbitTV-26.1.apk`：`37da0c60ace6f8fa136363554fd4d8c9dea4de9bf32a4bcec5e70b12e5704305`
- `mobile-app/build/OrbitPhone-26.1.apk`：`f0329ab424a8243520f7c00b447f5a51cc9d3d3cae509988ff4b079766d115ac`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 031 | 外部編輯後繼續累加舊字首 | `OrbitIME.latin` 非私人欄位在續打時比對游標前文，位置不符從新字母開始 | `externalEditStartsFreshEnglishPrefix` 原得 youn，現得 n；`privateTypingDoesNotReadPreviousTextForSuggestions` 確認禁止個人化時 0 次讀取 |
| 032 | 原字首大小寫相符卻先刪除再補字，拒寫時遺失文字 | `OrbitIME.select` 前綴相符只寫後綴 | `rejectedSuffixPreservesTypedLetters` 原 You 被清空，現保留且可重試成 YouTube。`playCompletionKeepsTextAfterCursor` 確認草稿游標後文字保留 |

### 26.2（253）檢查點：32 / 1,000

`testDebugUnitTest` 退出 0，167/167 通過，0 跳過。100 詞共 1,140 次操作。兩端簽章、模擬器升級、首頁版本與套件雜湊相符。一般欄位續打英文字母會多查詢前文，慢速編輯器延遲未量測。需要更換字首大小寫時仍受編輯器刪除後拒絕寫入及回復的限制。

- `build/OrbitTV-26.2.apk`：`6f867d96229404886774d33c90a30801e02c90631d01a56123425ca6fcba6071`
- `mobile-app/build/OrbitPhone-26.2.apk`：`656f4303a903f95ce9ac0fed49ac1d0b98451b8848e1581243ea221be9644f4f`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 033 | 編輯器只提供片段時誤判全文邊界，甚至把游標放入截斷字元中央 | `OrbitIME.cursorDelta` 在片段邊緣按需查鄰字並驗證絕對位置 | `partialWindowDoesNotTrapCursor`、`cursorCannotSplitTruncatedSurrogate` 修正前 BOUNDARY 或位置 2，現甲🌺乙可在 1、3 間雙向移動。`badOffsetsCannotWrapIntoSelection` 拒絕負值及溢位。77/77，MAX1 唯讀核對通過 |
| 034 | 遙控器按住確認鍵時切頁或換語言，放開會輸入新焦點的字 | `OrbitIME.onKeyDown` 先取消原有長按、連刪及確認狀態，再處理切頁、語言和文字按鍵 | `pageKeyWhileConfirmHeldCannotCommitNewPage`、`languageChangeDuringConfirmCannotPressNewLayout` 修正前誤送「液」及 q，現抬鍵不送，下一次 OK 正常 |

### 26.3（254）檢查點：34 / 1,000

`testDebugUnitTest` 退出 0，172/172 通過、無跳過。100/100 詞，780 次移動及 360 次確認。TV API 34 與手機 API 36 模擬器原地更新，首頁、簽章與安裝檔雜湊均核對，預設輸入法 Gboard 未變。尚未以實際遙控器驗證複合按鍵。

- `build/OrbitTV-26.3.apk`：`ee3ca140fcc995025862ee4220ad58751f64e87cf2f6f38f47deb15def387bd7`
- `mobile-app/build/OrbitPhone-26.3.apk`：`323ae71b8e6493aedb076baf3a263be756f68be24605c47122f87ed41f79736e`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 035 | 翻到不足 24 個字的末頁後返回，遙控器焦點跳到錯誤格子 | `Board.preferredCell` 記住使用者最後主動移動到的格子，短頁只暫時截斷 | `returningFromShortPageKeepsPreferredCell` 原選到索引 1，現回到 7；`movingOnShortPageUpdatesPreferredCell` 主動移動到 0 則保留 0。62/62，百詞操作次數不變，MAX1 唯讀核對通過 |
| 036 | 無障礙舊按鈕在鍵盤重排前可輸入不同鍵或上一頁的字 | `Board.target` 不接受已移除或等待重排的按鈕點擊 | `staleAccessibleKeyCannotTypeAcrossLayouts`、`staleAccessibleCandidateCannotSelectPreviousPage` 原誤送 q 與「一」，現不送字且更新後點擊正常 |
| 037 | 單頁展開仍顯示不能翻頁的箭頭和朗讀按鈕 | `Board` 同步省略無效箭頭、熱區及無障礙節點 | `singleGridPageOmitsInactiveNavigation` 原有多餘按鈕，現保留收合和候選。TV 模擬器檢視「ㄔ」1/12 有箭頭、「ㄓㄨㄥㄨㄣ」1/1 無箭頭 |

### 26.4（255）檢查點：37 / 1,000

`testDebugUnitTest` 退出 0，177/177 通過、0 跳過。100/100 詞、1,140 次。模擬器雙端首頁 v26.4，TV API 34 在試打欄檢視候選後已清除組字，還原 Gboard 與原啟用清單。無障礙節點由自動化測試驅動，未驗真人 TalkBack。MAX1 唯讀核對通過，25.3。

- `build/OrbitTV-26.4.apk`：`69748f625bd174af7e84c337df873842e59e44f2803011c4e5d8975f8913f060`
- `mobile-app/build/OrbitPhone-26.4.apk`：`97cbf01288a1f9b27f604f63ebfbb0dccef853bda1f063816102fb794b5d968b`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 038 | TV 系統選擇器關閉未觸發 onResume，首頁仍顯示舊步驟 | `Home.refreshSetup` 在重新取得視窗焦點時核對狀態，沒變化就保留原焦點 | `pickerReturnUpdatesHomeWithoutRestart` 原未更新，現雙向同步，`unchangedPickerCannotStealTrialFocus` 保持焦點。46/46 通過。TV API 34 同一 Activity 用系統選單切至 Orbit、切回 Gboard，確認依序顯示「預設輸入法」「第 2 步」，已還原原始 IME 清單 |

26.5（256）雙端覆蓋升級與首頁驗證通過，MAX1 唯讀檢查仍為 25.3。

- `build/OrbitTV-26.5.apk`：`def4caf0032cb06390e4be461bec8ca3d4846401c1cf0ec8b25874e330eda46d`
- `mobile-app/build/OrbitPhone-26.5.apk`：`3d2cd05c26eef7c0a6b34ccefa9d7b13c532e83fb9e8d4e964298cc1cd913c14`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 039 | TV 的舊撤銷確認框可清除後來建立的新配對 | `PairScreen` 核對對話框及配對身分，在狀態切換或退到背景時關閉舊確認框 | `staleRevokeCannotDeleteNewPair` 原誤刪新配對，現保留且重新確認仍能撤銷；`leavingPairScreenDismissesRevoke` 原未關閉，現關閉。54/54 |
| 040 | 手機解除配對確認開啟後新增的草稿未經提示被清除 | 手機 `Home` 比對草稿修訂號，變更後保留配對並要求重新確認 | `lateDraftRequiresFreshUnpairConfirmation` 原文字遭清空，現保留新文字及配對，重新確認仍可正常解除 |

### 26.6（257）檢查點：40 / 1,000

`testDebugUnitTest` 退出 0，182/182 通過、0 跳過。100 詞共 1,140 次，與基準一致。TV API 34、手機 API 36 模擬器覆蓋安裝、簽章、首頁版本及 SHA-256 核對通過。配對與延遲草稿使用合成資料，未對使用者實際配對操作。

- `build/OrbitTV-26.6.apk`：`e6cf6369c62c00b42208dc1617d2ea341c83eb3a835a96f552a271741db8e2bd`
- `mobile-app/build/OrbitPhone-26.6.apk`：`7c60389591ff1defc9ea4e90eb980783732719b36bc653393d1d7b6de2cb8530`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 041 | 私人欄位進入斷線狀態就誤開手機語音 | 手機 `Home` 在本次畫面生命週期按電視保留限制，收到該電視 READY 後才解除 | `reconnectCannotLiftPrivateVoiceBlockBeforeReady` 原於 DISCONNECTED 失敗，現斷線、重試、等待、忙碌、切換回原電視均保留限制；另一台可用、原台 READY 後恢復。67/67 |
| 042 | 手機錄音中換欄只在轉寫後丟棄文字，仍呼叫轉寫 | 手機 `Home` 保留錄音開始時的欄位，確定換欄、關閉或撤銷就取消 | `boundVoiceStopsBeforeTranscribingIntoChangedField` 原呼叫 1 次，現 0 次；同欄短暫重連、未綁定草稿不受影響。70/70，替身未上傳音訊 |
| 043 | 連按操作在斷線時被取消，第一筆成功讓整批看似已完成 | 手機 `Home.discardPending` 只統計尚未送出的操作，不計已在途者 | `interruptedBatchReportsUnsentEdits` 原僅顯示成功，現三筆中斷顯示兩筆未送，下一次正常操作不重複顯示 |
| 044 | 重連後新欄位提示蓋掉送達不明警告 | 手機 `Home` 將未確認警告與欄位切換提示一併顯示，到下一次操作時重設 | `readyAfterUnknownKeepsDeliveryWarning` 原警告消失，現保留兩者及原稿 |

### 26.7（258）檢查點：44 / 1,000

`testDebugUnitTest` 退出 0，188/188 通過、0 跳過。100/100 詞、1,140 次。兩台模擬器安裝雜湊和首頁版本相符，均保留 Gboard。網路中斷與重連使用測試事件，尚未在跨裝置漫遊時驗證。

- `build/OrbitTV-26.7.apk`：`533d15bc0806dab89ddb3585371d38197cc0954c42bd2f6b60e69911204fec04`
- `mobile-app/build/OrbitPhone-26.7.apk`：`d5ae3246d809cdd35cb14563500b8a0bbf09658cf19aa134ad51259037b575e1`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 045 | 設定版本及錄音秒數整數轉換會無聲截斷或溢位 | `VoiceProfile.integer` 使用精確整數轉換 | `fractionalProfileCannotMasqueradeAsSupportedVersion`、`recordingLimitCannotWrapOrTruncate` 原容許 1.9 和 4294967297，現拒絕；1、120、600 秒和舊版整數字串通過。29/29 |
| 046 | 儲存的非字串憑證可能轉為文字並通過驗證 | `VoiceProfile.Access` 先驗證原始欄位型態 | `wrongCredentialTypesNeverBecomeBearerStrings` 原接受 JSON null，現兩欄皆拒絕非字串，保留合法純數字字串 |
| 047 | 金鑰無法取得被外層例外誤判為一般解密失敗 | `VoiceProfile.readError` 追蹤包裝原因，保留更具體的永久失效判斷 | `wrappedMissingKeyPreservesRecoveryAdvice` 包裝前後提示相同，內層永久失效優先。31/31 |
| 048 | 潤稿串流有 UTF-8 BOM 時遺失第一個事件 | `VoiceApi.readPolish` 只剝除首行開頭的 BOM | `leadingBomDoesNotLoseFirstWord` 原「電影」，現「台灣電影」 |
| 049 | 串流交錯不同候選時混合答案 | `VoiceApi.readPolish` 依 index 0 取主答案，未標號沿用首筆 | `alternativesCannotInterleaveIntoDraft` 原「台灣其他答案電影」，現僅「台灣電影」，另驗排在第二的主答案與缺少主答案 |
| 050 | 非法 UTF-8 被默默替換後當成有效文字 | `VoiceApi` 串流與整份回應使用嚴格解碼 | `invalidEncodingCannotBecomeReplacementText` 原接受非法位元組，現拒絕；合法替換符仍可通過 |

## 第一階段報告：001–050（5%，尚餘 950 項）

基準 25.5（246）→ 26.8（259）。依主因只計一次：語音及設定 17（001–004、009、015、018、023、024、041–042、045–050）；鍵盤與輸入 16（005–008、019–022、028–035）；配對與傳輸 11（010–011、016–017、025–027、039–040、043–044）；效能 3（012–014）；無障礙及首頁 3（036–038）。

- `testDebugUnitTest` 退出 0，128 → 195 通過，0 失敗、0 跳過。100/100 詞仍需 780 次移動與 360 次確認，總計 1,140。`git diff --check` 指定程式與版本檔通過。
- 012–013 主機配置量中位數分別減少約 19% 和 47%。注音耗時由 39,995 至 40,768 µs，未證明變快；英文短字首由 7,459 至 1,448 µs。不是實機延遲或峰值記憶體。
- 電視 `build/OrbitTV-26.8.apk`：`831105c7c68da7fc2c32dec94b8d48d8b4dd24a75fba2eb6a2e50453ec5dcae8`。
- 手機 `mobile-app/build/OrbitPhone-26.8.apk`：`b8a456d9f2b7cbcb38167a2439bcb74ccbd9e390b727d96f3f4e1701f75e7ae2`。
- 原簽章、TV API 34 與手機 API 36 模擬器覆蓋安裝、首頁版本與安裝檔雜湊核對成功，均維持 Gboard。SK1 最後驗證為 25.7；MAX1 為 25.3。未部署 26.8 至實機，未驗證真人語音、真實模型、實體掃碼、長時間漫遊或弱效能編輯器。測試及修改未提交。
- 從 051 續接。下次階段報告為 100 項。每項保留重現、實作與結果；無法重現者不列計。

後續部署：SK1 由 25.7 覆蓋升級至 26.8，簽章相符，實機 base.apk SHA-256 與上表相同。預設仍為 Orbit，待機中未試打；舊程序因更新結束，尚未驗證喚醒後重連。

## 第二階段（051–100）

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 051 | 未知語音模式誤啟用潤稿，非字串模式使設定頁崩潰 | `SpeechInput.Mode.read` 區分缺值與無效值；缺值維持自動，無效值僅辨識，不回寫 | `invalidModeNeverOptsIntoExtraTransmission`、`wrongModeTypeStillAllowsSettingsRecovery` 原失敗，修正後與 `modePersistsAndAutomaticOnlySkipsSearch` 皆通過。26.9（260）語音、手機介面及電視路由回歸 103/103，退出 0 |

### 26.9（260）檢查點：51 / 1,000

回歸修復（不另計數）：049 將損壞的 index 當成其他候選，可能略過「明天不出門」的「不」。`malformedMiddleDeltaCannotSilentlyShortenPolish` 原未拋錯，現拒絕 null、負數及字串索引，沒有索引的舊格式仍支援。`testDebugUnitTest` 退出 0，197/197 通過，百詞 100/100、780 次移動、360 次確認。`git diff --check` 程式及版本檔通過。

雙端建置並驗簽成功，未部署。`build/OrbitTV-26.9.apk` SHA-256 `dc5bac55396b4a3cc09c0df11d7dba2068ce30af6feacb94a153193ca9982562`，`mobile-app/build/OrbitPhone-26.9.apk` SHA-256 `c70076109ae9f374bda1e7665e21bd6b38d1d4141ac761eaa5ec2668210cb010`。

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 052 | 合法 UTF-8 裡的 JSON 跳脫可產生孤立代理碼 | `VoiceApi.checkedText` 在回應合併後檢查配對 | `escapedSurrogatesMustPairAcrossTheCompletedReply` 原未拒絕孤立碼，現高低孤立碼均拒絕，跨兩個事件的 😄 保留 |
| 053 | 手機語音插入或取代可切開草稿中的表情符號 | `Home.beginVoice` 錄音前檢查兩個選取端點 | `voiceCannotReplaceHalfAnEmoji` 原啟動一次，現不錄音、按鍵釋放、原稿不變，反向完整選取仍啟動 |

### 27.0（261）檢查點：53 / 1,000

兩個並行 Gradle 工作爭用報告目錄失敗，未採計。改為依序執行後 `testDebugUnitTest` 退出 0，199/199，百詞 100/100，780 次移動、360 次確認。雙端原簽章、模擬器覆蓋安裝、首頁 v27.0、預設 Gboard 及安裝雜湊皆核對完成。MAX1 唯讀確認 25.3，SK1 未再部署。語音使用合成串流及手勢替身，沒有真人錄音。

- `build/OrbitTV-27.0.apk`：`2fda3adecdb531e4f3398bfffe8349888e908f6141def86657cc9870257c5683`
- `mobile-app/build/OrbitPhone-27.0.apk`：`8245dd537971781785bd496ee60b0047edb3ea262bd4897473486e10922c9a47`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 054 | 貼入的破損草稿可進入送出流程，UTF-8 編碼會替換不完整字元 | `Home.send` 在確認前與 `VoiceApi` 共用 `Wire.validText`，不變更編輯指令 | `damagedDraftCannotBeSentAsReplacementCharacters` 原顯示送出確認，現提示未送出並保留原文，修正後可確認。手機、語音、重連、電視接收 66/66 |
| 055 | 損壞別名被轉成文字而取代電視名稱 | `PairStore.validAlias` 統一讀取、重新配對與改名檢查，讀取不回寫 | `corruptAliasCannotReplaceTvIdentity` 原「臥室」顯示成 false，現無效別名回退到電視名稱；`localTvAliasSurvivesAddressChangeAndRePairUntilCleared` 合法別名保留。38/38 |
| 056 | Play 草稿限制只在手機與語音入口檢查，遙控器與英文補字可超限 | `OrbitIME.replaceDraft` 先計算替換後的容量，成功才改文字及游標 | `playLimitAlsoAppliesToRemoteKeys` 原游標到 65,537，現停於 65,536，刪除後可恢復；`oversizedPlayCompletionKeepsOriginalPrefix` 超限保留原字首、候選和游標，等長替換成功 |

### 27.1（262）檢查點：56 / 1,000

`testDebugUnitTest` 退出 0，203/203 通過，百詞 100/100，780 次移動、360 次確認。程式與版本檔 `git diff --check` 通過。雙端原簽章、版本與 SHA-256 已驗證；MAX1 唯讀確認 25.3，未部署 27.1。

- `build/OrbitTV-27.1.apk`：`7284d72684ad2c6d600f70c7e6aaaf65bd2a541e15f7f05945de9eceb00ae4fa`
- `mobile-app/build/OrbitPhone-27.1.apk`：`9d339b23d0d819ab3d34e5d1d6887583add91d5ce579ebf0a1146a19be4f7481`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 057 | 隱藏鍵盤後舊按鍵與觸控仍能修改草稿或注音 | `OrbitIME.onWindowHidden` 取消按鍵、連刪及方向重複；`Board.cancelTouch` 只清手勢 | `hiddenKeyboardCannotResumeOldRemotePress` 原「1」被刪；`hiddenKeyboardDropsOldFingerButKeepsReading` 原「ㄅ」多出「ㄚ」。現保留原內容、新操作正常，114/114 通過，MAX1 唯讀 25.3 |
| 058 | 系統搜尋接手時非字串目標使外部搜尋崩潰 | `Sk1Voice` 僅在無設定時使用舊預設，無效及自指目標提示重選 | `corruptSearchPreferenceCannotCrashOrRedirect` 原 ClassCastException；`searchRetainsLegacyAndChosenTargets` 自訂及舊預設正常。測試結束關閉診斷視窗，排除跨案例攔截 |
| 059 | 遙控器音源設定型態損壞使設定頁崩潰 | `RemoteSources` 來源無效時拒絕選取，標籤異常不改路由，校準非布林不啟用單次 | `brokenMicSettingsNeverSwitchToAnotherSource` 原 `choice` 型態錯誤，現拒絕備援、可重選 USB、可重新校準 |

### 27.2（263）檢查點：59 / 1,000

`testDebugUnitTest` 退出 0，208/208，百詞 100/100，780 次移動、360 次確認。雙端 APK 建置驗簽成功。MAX1 只讀確認 25.3，未實機部署，搜尋與音源使用 Robolectric。

- `build/OrbitTV-27.2.apk`：`4e4f9c6f557e0efe813d3132180cfe9f01e5675810b8e6977c2805ac442f12ff`
- `mobile-app/build/OrbitPhone-27.2.apk`：`b2b63ed0409624d91963126a8945144355270daeeaa4beb1aa16eecb40a8bac8`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 060 | 診斷頁觸控、OK、Enter 共用按鍵代號，另一操作放開會提前停止錄音 | `VoiceSetup.testKey` 另核對按下來源，保留 F5 廣播行為 | `diagnosticReleaseMustMatchTheOriginalControl` 原觸控時 OK 放開即結束，現兩方向都只接受原控制放開。滑出取消、遙控器及語音輸入回歸 44/44 |
| 061 | 手機系統麥克風結束時已靜音仍將前段送往辨識 | `SpeechInput.record` 共用原有靜音檢查，僅在明確靜音時取消 | `silencedPhoneMicNeverUploadsPartialRecording` 合成音訊辨識呼叫 1 → 0，未知狀態仍正常送出一次；112/112 |
| 062 | 電視收合、退格或手機取代不完整選取範圍可能切開表情符號 | `OrbitIME` 檢查選取端點及替換內容；手機與 TV 共用 `Wire.splitsPair` | `collapseCannotLeaveCursorInsideEmoji`、`deleteCannotOrphanHalfAnEmoji` 原回報 EDITED，現拒絕危險端點，保留原文；正反選取、非零偏移與完整字元正常 |

### 27.3（264）檢查點：62 / 1,000

`testDebugUnitTest` 退出 0，212/212，百詞 100/100、780 次移動、360 次確認。雙端建置及驗簽通過，MAX1 唯讀確認 25.3；未部署。

- `build/OrbitTV-27.3.apk`：`f7c91e517b67b003ea85d656468036b0891ca742d685bf1840deacb5dd647771`
- `mobile-app/build/OrbitPhone-27.3.apk`：`031462e090e0367a7b0d7aeae72a2dcc8a536a2e2d9a6bd93363ce6f3e35d330`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 063 | 多行欄位禁止 Enter 動作時自訂 actionId 仍觸發傳送 | `OrbitIME.newlineOnly` 共用標籤與提交判斷，換行被拒絕不改送其他動作 | `multilineEnterCannotTriggerCustomSend` 原執行動作 123，現只換行；解除旗標後仍可執行自訂動作。117/117，MAX1 唯讀 25.3 |
| 064 | 候選頁寬改變只換算頁首，焦點可能改到翻頁箭頭 | `Board.layoutKeys` 以絕對候選位置重算頁與欄 | `resizingPreservesHighlightedCandidateAcrossPages` 原「壬」變「›」，現在每頁 6→2→6 仍可確認輸入「壬」 |

### 27.4（265）檢查點：64 / 1,000

`testDebugUnitTest` 退出 0，214/214，百詞 100/100、780 次移動、360 次確認。雙端模擬器覆蓋安裝、首頁 v27.4、原簽章及安裝雜湊核對通過，預設維持 Gboard。MAX1 唯讀 25.3；未部署實機。多行換行和候選重排用 Robolectric 驗證。

- `build/OrbitTV-27.4.apk`：`dd1f414302ecd7efb93af358d7bd5110411403b069c67af1d7fd8026d99ce12b`
- `mobile-app/build/OrbitPhone-27.4.apk`：`54a406c6653d475ce3a740f9b40493c782ee648f69d73f15cd8837e4422c69ae`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 065 | TV 解析度切換後方向定位沿用舊像素座標 | `Board.onSizeChanged` 按新寬度換算水平定位 | `tvResizeKeepsVerticalMovementInSamePadColumn` 原 1280→1920 從 5 跳到 ㄜ；現來回 2→5→8→5，74/74，百詞 1,140 次。MAX1 唯讀 25.3 |
| 066 | MAX1 成功提示跨欄位或與下次失敗同時顯示 | `Board.clearVoiceComplete` 在 `OrbitIME` 換工作階段與開始錄音時取消舊提示 | `max1SuccessDoesNotSurviveFieldChangeOrNewFailure` 原換欄未清，現畫布保留當次失敗訊息、無舊成功提示，120/120。MAX1 唯讀 25.3 |
| 067 | 編輯器暫時拒絕刪除後重選入口消失 | `OrbitIME.reselect` 成功或原位置失效才清除紀錄 | `refusedReselectionCanRetryOnlyAtOriginalWord` 原拒絕後無法重試，現重試成功只扣一次學習，移動游標後仍不刪字 |

### 27.5（266）檢查點：67 / 1,000

`testDebugUnitTest` 退出 0，217/217，百詞 100/100、780 次移動、360 次確認。雙端原簽章，MAX1 唯讀 25.3；未部署。

- `build/OrbitTV-27.5.apk`：`9bdd1c5ecaa35c43bffd16d6334f8c9cb0680125fab2b2777c51b8d9c459bdc4`
- `mobile-app/build/OrbitPhone-27.5.apk`：`691f36a80c1900fd5716c66a23c0a47def2070d85ef6577ef91bf4837c4180d0`

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 068 | 可用鍵位元陣列依 Unicode 值配置大量空白位元 | `Words.Sounds` 用 long 表示 37 個注音與 4 個聲調，`Media` 共用 | `LookupComparison` 1,472 組一般及 8,036 組含媒體輸出兩版逐組正規化後總 SHA-256 不變，`TestWords`、`MediaChecks` 通過。75/75，百詞 1,140 次。MAX1 唯讀 25.3 |

068 量測：`build/probe-pre68` 與 `build/probe-post68`，JDK 17、512 MiB、`AllocationProbe` 兩輪預熱三輪量測。整批執行緒配置中位數 5,199,984 → 4,332,664 B（−16.68%）；耗時 39,718 → 39,878 µs，不推論提速或實機峰值。輸出包含候選順序、精確數及全部可用鍵，SHA-256 分別為 `b98f67c517dc65ecc5f1e2c438b92d592bbfa9ceb4b1c4c73f7fbc38dcaf98f1`、`e60ed33fd95e2d4300304459bef7afc3b3ae98b24c56397fa314b565ee3ecc2b`。媒體核對 957 基礎詞、4,196 延伸、5,021 組完整與縮寫，其中 76 組縮寫不在前六。

| 編號 | 類別與原因 | 改善及檔案 | 驗證與回歸 |
|---|---|---|---|
| 069 | 第二支遙控器的放開與長按能結束第一支的操作 | `OrbitIME` 按鍵記錄改存裝置 ID，過濾其他裝置事件 | `otherRemoteCannotFinishConfirmationOrStopMovement` 原提前輸入「ㄅ」；`foreignBackLongPressCannotDelete` 原「12」刪為「1」。現原裝置才可完成 |

### 27.6（267）檢查點：69 / 1,000

`testDebugUnitTest` 退出 0，219/219，百詞 100/100、780 次移動、360 次確認。雙端原簽章，MAX1 唯讀 25.3；雙裝置事件為合成測試，未實機部署。

- `build/OrbitTV-27.6.apk`：`ecd36c6ea3f975ef734955cd3ba98f43de65831c5bd2789f4dd4354fe0c37f26`
- `mobile-app/build/OrbitPhone-27.6.apk`：`1a30a4acc4a9461ec36f76cb3510f5e33cc6fa91fcd9240bd920b3a27b36d384`

### 27.7（268）檢查點：70 / 1,000

070 換欄後實體鍵連發誤改新欄位。`previousFieldRepeatCannotEditNewField` 原將「保留」刪為「保」。`OrbitIME.onKeyDown` 在變更文字及取消語音前攔截沒有本欄按下紀錄的重複鍵。同欄退格與數字連發仍正常。篩選回歸 125/125，百詞 100/100、780 移動、360 確認，退出 0。

`build/OrbitTV-27.7.apk` SHA-256 `adcd66b2042246b162450a11118120e14630e3cfaed333654e7276a371fdd5e9`，原簽章。SK1 從 26.8 覆蓋安裝，實機雜湊相同、預設輸入法與語音元件保留。待機未試打。MAX1 唯讀 25.3。此版未建置手機 APK。

### 27.8（269）檢查點：71 / 1,000

071 返回未放開即按下其他編輯鍵或 OK，舊返回的短按與長按會清掉新注音「ㄅ」或刪掉數字「1」。`OrbitIME.onKeyDown` 取消待執行的退格並消化原返回鍵直到放開。`pendingBackCannotCancelNewComposition`、`pendingBackCannotEraseNewDigit` 原均失敗，現保留新輸入且下次返回仍有效。全套 `testDebugUnitTest` 退出 0，222/222，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3，SK1 維持 27.7，未部署此版。

- `build/OrbitTV-27.8.apk`：`2178a1f5f3e18c748539e0c81a0edb21d1daaf2b3cde363ae9405a4a1b5df70c`
- `mobile-app/build/OrbitPhone-27.8.apk`：`07631b21d8fdc7309ba0ea9b28f1b5c43b0f4eb53ceb5debe5c84bc9bd1349f9`

### 27.9（270）檢查點：72 / 1,000

072 `EditorInfo` 物件與連線未換，但欄位 ID 或套件已變時，手機送字仍回 OK，語音回傳也誤寫「舊欄位」。`OrbitIME.sameField` 以開啟時的欄位及套件快照核對兩條路徑。`reusedEditorCannotReceivePreviousFieldCommands`、`reusedEditorCannotReceivePreviousFieldVoice` 原均失敗，現拒絕舊操作，正式重啟後正常輸入。合成換欄，篩選回歸 151/151、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 28.0（271）檢查點：73 / 1,000

073 `OrbitIME.settle`、`emit` 過早清掉候選與重選紀錄。分隔字元成功寫入後才清理，拒寫時保留重試機會與 Play 容量提示。`rejectedSeparatorKeepsCompletionAvailable`、`rejectedDigitKeepsLastWordReselectable` 原遺失 You 字首與中文重選，現可補全 YouTube、重選中文。全套 226/226、退出 0，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3，未部署。

- `build/OrbitTV-28.0.apk`：`e1ccce7d667ef11ed08b64d55dc8cafd71acf87134f4c892542465c4a46425ad`
- `mobile-app/build/OrbitPhone-28.0.apk`：`2c4c77557b3217da743ebc78902c1120f24487710a2072901213d20f39e9e4c1`

### 28.1（272）檢查點：74 / 1,000

074 密碼欄 `abcde` 選取 `bc` 後退格原留下 `bcde`。`OrbitIME` 只依初始選取與選取回報保留是否選取，選取時以空字串替換，成功才重設。`passwordBackspaceDeletesSelectionWithoutReadingIt` 正反選取、拒寫再試、連續刪除正確，不擷取密碼；`passwordReplacementBeforeSelectionCallbackResetsBackspace` 驗證 PIN 替換後立即退格。倚賴編輯器回報選取位置。133/133，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 28.2（273）檢查點：75 / 1,000

075 `English.suggest`、`OrbitIME.latin` 依剛輸入的網域片段及現有後綴表排列候選。`taiwanDomainCompletesWithOneConfirmFromFirstCandidate` 原首格補出 `site.com.com`，現 `.com.`、`.edu.`、`.gov.`、`@yahoo.com.` 從候選首格補成台灣網域只需確認，省一次向右。保留 `.com`，一般 `site.` 排序不變。

全套 229/229，百詞 100/100、1,140 次操作。`TestWords` 注音 172,621 筆及英文檢查通過；`EnglishComparison` 舊版 `build/probe-post68` 與本版 `build/tests` 各 102,141 組無前文查詢，完整 SHA-256 同為 `85b883e302a2e59e7fce0da3e5f0413f3ea8cd7349e916a85a9df4c4192623d8`。上述退出 0，MAX1 唯讀 25.3，未部署。

- `build/OrbitTV-28.2.apk`：`b9abe6b08b421149695f58681146f30e67ae0af3ea048cd86cc8d6aed00e113d`
- `mobile-app/build/OrbitPhone-28.2.apk`：`c2518b7ba4fe2248336127f7f8db7d71fd65c8de18b1f3a1bdb2bf40f029801c`

### 28.3（274）檢查點：76 / 1,000

076 `Board` 在候選陣列更換時取消舊候選與空白選字手勢。`backspaceDuringCandidateTouchCannotSelectReplacement`、`backspaceDuringSpaceTouchCannotCommitDifferentReading` 原按住「周杰倫」或空白後退格再放開，誤送「張杰」；現保留「ㄓㄐ」，重新點選可送出，單純重繪不取消按鍵。136/136，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 28.4（275）檢查點：77 / 1,000

077 `Board.resetVoiceInteraction`、`OrbitIME.beginVoice` 先解除舊語音觸控再交給新操作。`oldVoiceFingerCannotStopLaterRecording` 原舊抬指提前停止新錄音一次；`oldVoiceCancellationCannotDiscardRemoteRecording` 原舊取消事件丟棄新遙控器錄音。現新錄音可正常停止、回填。替身測試，無實際收音。160/160、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 28.5（276）檢查點：78 / 1,000

078 手機 `Home.send` 的確認回呼只核對欄位和草稿版本，同欄重連後舊按鈕事件仍能進入送出狀態。現在只接受目前顯示的確認框一次。`dismissedConfirmationCannotSendAfterSameFieldReconnect` 原舊回呼使送出按鈕停用，現保留草稿與新視窗，重新確認並收到 OK 才清稿。離線替身，未實際傳送。全套 234/234、退出 0，百詞 100/100、1,140 次操作。雙端驗簽，未部署。

- `build/OrbitTV-28.5.apk`：`ce0b84dafe122fb27c3801f257046b35c458a6d774661711c4e70389d5688ae5`
- `mobile-app/build/OrbitPhone-28.5.apk`：`49c04047ef21b4ab679dace038ea0280ffc4858a6ebe20f4b01a0a7e2f24c443`

### 28.6（277）檢查點：79 / 1,000

079 手機別名與原始名稱只有全形或不換行空格時，舊版目的地顯示空白。`Invite` 共用邊界清理與名稱備援，`PairScreen` 依裝置名、型號、廠商、「電視」回退；`PairStore` 保留有效別名、名稱中間空格與舊資料。`unicodeSpacesCannotHideTvName`、`originalTvNamesNeverDisplayOnlySpaces` 原均顯示空白，現正確回退，涵蓋分隔符及 40 字邊界。手機 75/75，完整回歸 236/236、退出 0，百詞 100/100、1,140 次操作。雙端驗簽，未部署。

- `build/OrbitTV-28.6.apk`：`aaa575790a878c414574558d53a67bcd0e21728c9aecedc2e552cc921640569b`
- `mobile-app/build/OrbitPhone-28.6.apk`：`68ac55d301614fcedd885637d8c1cb52193bbc8965a48ad195d43f945bdd59ff`

### 28.7（278）檢查點：80 / 1,000

080 `PairScreen` 到期處理經 `clear()` 關閉連線，會搶在已保存配對的回條之前執行。`Remote.awaitingScan` 限定自然逾時只關閉尚未處理的當前邀請，不改有效期與主動撤銷。`timeoutCannotInterruptSavedPairBeforeReply` 合成交錯原配對結果為空，現保留已保存結果、失敗回條，未配對則正常結束。配對、重連與手機回歸 97/97、退出 0。MAX1 唯讀 25.3，未部署。

### 28.8（279）檢查點：81 / 1,000

081 `VoiceApi.checkedText` 原接受純全形空白等無內容回應。現在只有空格、控制或格式字元的轉寫視為空，潤稿則走原文回退。有內容的字距和組合表情保留。`invisibleModelTextCannotReplaceOriginal` 修正前未拒絕空白；`invisiblePolishFallsBackToRecognizedText` 驗證最後回填「測試」與保留提示。合成串流，未連外。全套 239/239、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

- `build/OrbitTV-28.8.apk`：`388125e3b12ddc8a46ac6cc3d91f4ccf62362f09978b0a6b2275c0405c99a44d`
- `mobile-app/build/OrbitPhone-28.8.apk`：`de5dd4f4f74c53e513092986df3b01d54ce6d90102aa172a3a3d14f51afa9838`

### 28.9（280）檢查點：82 / 1,000

082 `VoiceProfile` 先前接受 JSON 跳脫的單邊代理字元與純空白潤稿提示。新匯入與儲存共用 `Wire.validText`、`VoiceApi.hasContent`，不修改舊設定載入規則。`unusablePromptCannotReplaceWorkingProfile` 原未拒絕破損提示，現拒絕且保留原資料，合法多行、表情及空格不變。語音相關測試 89/89、退出 0，MAX1 唯讀 25.3，未部署。

### 29.0（281）檢查點：83 / 1,000

083 診斷頁關閉通知延遲到達會關掉新視窗。`VoiceSetup.diagnose` 重開前先解除舊監聽，關閉與輸入事件只處理當前視窗。`previousDiagnosticCannotCloseOrStartReopenedTest` 原新視窗消失，現保留新視窗，舊按鍵不能啟動，新按鍵可啟動，關閉即取消。替身未實際錄音。完整測試 241/241、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，SK1 維持 27.7，未部署。

- `build/OrbitTV-29.0.apk`：`1b577714a8126f20543bd63bed9d810c368b25da08d77506e34766ea0e5d2bc0`
- `mobile-app/build/OrbitPhone-29.0.apk`：`424d0329b92d4c2267c8850afe1b290ff8cb8c98f143ba12f607b3dcd4cef20b`

### 29.1（282）檢查點：84 / 1,000

084 非 Play 欄位由一般文字切為搜尋時，原工作仍按先前決定潤稿。`OrbitIME.onStartInputView`、`SpeechInput.setSearchField` 比對進行中的潤稿決定與新政策，不同則取消，不清同欄組字。`changingSearchPolicyCancelsOnlyOldSpeech` 原持續錄音，初修後 `searchRestartMustCompareWithRunningSessionPolicy` 又重現同時切快速模式的漏判。最終篩選回歸 189/189，包含固定模式、同欄重啟和新錄音，退出 0。百詞 100/100、1,140 次操作，MAX1 唯讀 25.3，未連外或部署。

### 29.2（283）檢查點：85 / 1,000

085 `Words.learningKey` 依原格式逐字計算，`OrbitIME` 學習、排序和重選共用，不再為每個候選建立拼接字串。`tests/LearningProbe.java` 比對 172,621 筆原鍵值及 37 組完整排名一致。JDK 21.0.13.1，512 MiB，37 注音、3,918 候選、34 學習紀錄，每批 100 輪，4 批預熱、3 批量測。配置 31,910,400 → 22,396,000 B（−29.82%）。

初測新版與建置並行，時間中位數 21,515 → 23,989 µs。建置結束後 `taskset -c 6-9`，`build/learning85-before` 與 `build/learning85-after` 按 ABBA BAAB 交錯跑 8 個 JVM，各 12 筆，中位數 20,559 → 8,919.5 µs，24 筆校驗值皆 −1642295296。僅代表本機基準，不外推 Android。全套 244/244、退出 0，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3，未部署。

- `build/OrbitTV-29.2.apk`：`c073c2fe46265f3692740796adbc7e623e4a231856c2fd585ebe31233f78a8c6`
- `mobile-app/build/OrbitPhone-29.2.apk`：`badd8fb4eeabd1ed5120f17d4c23eda97bb36499fd369825e27b0b3c1a7a0294`

### 29.3（284）檢查點：86 / 1,000

086 `OrbitIME.select`：編輯器不提供游標前文時，輸入 `you` 再移到開頭仍插入舊字尾。`completionChecksSelectionWindowWhenPrefixReadUnavailable` 修前失敗，修後用非私人欄位可用的選取快照比對字首；私人欄位不額外擷取，兩種查詢都不可用時仍保留舊行為。篩選回歸 143/143，退出 0，百詞 100/100、780 移動、360 確認。

SK1 由 27.7 原簽章覆蓋升級，`pm install -r` 成功，首次安裝時間及預設 Orbit 不變，裝置和 `build/OrbitTV-29.3.apk` SHA-256 同為 `e04f5129040bebeb75eb336f21b1ca90dd88838310b48732651d5c7bc5012e39`。休眠中未試打。

`mobile-app/build/OrbitPhone-29.3.apk`：`987e47d774ff3f7ca800feee04067be17649391eb79646c196a1e31325155064`。MAX1 唯讀 25.3。

### 29.4（285）檢查點：87 / 1,000

087 英文大小寫替換先刪字再寫，遭拒後 `ayou!` 變 `a!`。`OrbitIME.select` 改為確認選取內容再一次替換，失敗則還原游標。私人欄位或無法定位時只補尾碼，保留原字首大小寫。`rejectedCaseCorrectionPreservesTypedLettersAndCursor` 原失敗；初修 `ignoredSelectionCannotDuplicateCaseCorrectedPrefix` 仍失敗，補核對後全套 248/248、退出 0，百詞 100/100，780 移動、360 確認。MAX1 唯讀 25.3；未部署 29.4。

- `build/OrbitTV-29.4.apk`：`f2e3451e76bd1bf5e8cb1fc41fae6a491ebeabfbac9a407d59743678da59caea`
- `mobile-app/build/OrbitPhone-29.4.apk`：`23bd8c8230cabfef88529f3772d0eda5e4d5f9f3eefaa65eaf94474400f961a5`

### 29.5（286）檢查點：88 / 1,000

088 `OrbitIME.submit` 忽略自訂動作拒絕結果。`refusedCustomSearchCanRetryWithoutRepeatingPlayDraft` 原在草稿 `123` 寫入後缺少重試提示。現明示動作未執行，第二次按鍵只重試動作，不重寫草稿，成功後提示清除。篩選 146/146、退出 0，百詞 100/100，780 移動、360 確認。MAX1 唯讀 25.3，未部署。

### 29.7（288）檢查點：89 / 1,000

089 編輯器回報有選取卻不提供選取文字時，`甲🌺乙` 反選花朵退格，原誤刪甲。29.6 修退格後 `hiddenPartialEmojiSelectionCannotBeErased` 增測手機替換半個表情仍得到 OK。29.7 `OrbitIME.safeSelection` 共用選取範圍核對；私人欄位不額外取文，密碼沿用原處理。完整反選、連續刪除、私人欄拒絕、半個表情拒絕、完整表情手機替換均通過。依賴編輯器提供選取回報。全套 252/252、退出 0，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3，未部署。

- `build/OrbitTV-29.7.apk`：`46d88e2ba0fb15b6ab7bf210bbe0e17d3706e2f08dd3b2b7ae7f282eebaa85d9`
- `mobile-app/build/OrbitPhone-29.7.apk`：`f53fc06083df37d34087498cfcf2bc1e0ee05a5c433026722936f02f29659fde`

### 29.8（289）檢查點：90 / 1,000

090 `Board.draftPreview` 共用手機及電視的 Play 預覽。原本在游標前 28、後 12 個 UTF-16 單位截斷，可能各留下半個表情。遇到代理對時將相應邊界向外延伸一格。`playPreviewKeepsEmojiWholeAtBothEdges` 原在 Canvas 文字比對失敗，修後兩版面均保留兩端的 🌺 與 🌍，游標與原稿未改。篩選 150/150、退出 0，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3；驗證繪製字串，未驗證實機字型或複合表情。

### 30.0（291）檢查點：91 / 1,000

091 手機取消解除配對後舊確認事件仍刪除 `test-tv`。29.9 修一般入口，篩選 64/64，但補測無法讀取的配對，按「保留」後延遲事件仍使兩筆變一筆。30.0 `Home.confirmRemoval` 僅接受當前顯示的確認一次，關閉連線時撤銷；各自保留電視身分、草稿版本與移除條件。`lateDraftRequiresFreshUnpairConfirmation` 和 `unreadablePairRequiresConfirmationAndOnlyRemovesOneEntry` 驗證取消、舊事件、重新確認及資料保留；全套 253/253、退出 0，百詞 100/100、780 移動、360 確認。使用本機測試配對，未操作實機配對或部署。

- `build/OrbitTV-30.0.apk`：`46adca0f592e4bff42e8a5cd047ed994a597bc2fca3789b479414f7b2e1787fc`
- `mobile-app/build/OrbitPhone-30.0.apk`：`09ba1a88b21809a36e5bc4aab5cba8f9211ef3e49a09cff25e399436937d1b60`

### 30.1（292）檢查點：92 / 1,000

092 `PairStore.entries` 原只讀取首個陣列，兩段配對資料串接後仍允許改名覆寫。現在讀到結尾，只允許尾端 JSON 空白。`renameCannotDiscardTrailingPairRecords` 原改名成功，修後額外陣列、換行再接陣列、NUL 與尾註均拒絕改名及移除，原值逐字保留；合法空白正常。手機首頁、配對、重連與路由 87/87、退出 0，未修改真實配對。

### 30.3（294）檢查點：93 / 1,000

093 模擬偏好設定更新記憶體但回報寫入失敗，`failedPairWriteCannotChangeNextOperation` 仍讀到「客廳」而非 TV。30.2 配對修正後全套 255/255；補測 `failedVoiceSaveKeepsPreviousProfile` 仍讀到新合成設定。30.3 `PairStore.commitOrRestore` 在失敗時還原受影響鍵，涵蓋手機配對、改名、位址、選擇、移除、舊版遷移與語音設定。電視撤銷機制不變。全套 256/256、退出 0，百詞 100/100、780 移動、360 確認。僅驗證程式內回復及重試，未模擬實機斷電或保證故障磁碟寫入，未部署。

- `build/OrbitTV-30.3.apk`：`5e5369e80f29c8a916f400a7e801bfab5a465e655215a8cb73f3cf2c2818122c`
- `mobile-app/build/OrbitPhone-30.3.apk`：`3dfa102f2f75b971d332bccfb99e04218e8e25358e55c56258261ea78d4907f8`

### 30.4（295）檢查點：94 / 1,000

094 `VoiceApi.readPolish` 先收到部分內容再收到主候選拒答時，原將殘句當成功。`refusedPolishCannotReturnOnlyTheOpeningWords` 原未拋錯，現遇非空拒答交回既有失敗處理，忽略備選拒答及空值。`refusalAfterPartialPolishKeepsEntireOriginal` 確認只交付原始轉寫且有提示。離線語音及百詞 76/76、退出 0，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3，未連外或部署。

### 30.5（296）檢查點：95 / 1,000

095 手機 Play 搜尋原已組 `ㄓㄨ`，提示卻仍為空稿指引。`Board.draftPreview` 只在手機游標旁顯示待選注音。`playPhoneShowsPendingReadingAtInsertionPoint` 原在空稿 Canvas 斷言失敗，修後空稿、既有文字中間插入、提示優先、選字前不改原稿、選字後移除標記及電視獨立注音列都通過。篩選 151/151、退出 0，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3；未實機檢視字型。

### 30.6（297）檢查點：96 / 1,000

096 `Board.target` 原本依位置將舊無障礙按鈕改派給不同名稱，排版完成後舊節點誤輸入 `q` 或「液」。`staleAccessibleKeyCannotTypeAcrossLayouts`、`staleAccessibleCandidateCannotSelectPreviousPage` 修前都失敗；修後不同名稱換節點，同位置同名按鈕保留，舊事件失效，新節點可操作。全套 259/259、退出 0，百詞 100/100、780 移動、360 確認。雙端 30.6 APK 已驗簽；MAX1 唯讀 25.3，未部署或實測 TalkBack。

### 30.7（298）檢查點：97 / 1,000

097 遙控器返回鍵未判定長短按時，`phoneCannotAcknowledgeTextDuringPendingBack` 原送字取得 OK，可能被待執行退格刪除。`OrbitIME.receivePhone` 現回 BUSY 並主動通知，取消後恢復。手機同步提示按鍵忙碌。本機通道驗證 BUSY → READY，取消後保留內容，長按結束可正常送字。篩選 186/186、退出 0，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3，未以實體手機連線。

### 30.8（299）檢查點：98 / 1,000

098 手機收到 BLOCKED 操作回覆卻未收到另發的狀態時，原仍就緒。`Link.finish` 在回報結果前同步私人狀態，若已有不同就緒欄位則忽略舊欄位的狀態變更。`blockedReceiptProtectsCurrentButNotNewEditor` 原狀態事件為 null，修後本機回環驗證停用、拒絕重送、恢復及新欄位不受舊回覆影響。重連、手機首頁與跨端輸入 67/67，退出 0。未部署。

### 30.9（300）檢查點：99 / 1,000

099 App 指定「發布」與自訂動作 123 時，鍵盤原顯示「搜尋」。`OrbitIME.customAction` 統一顯示與提交判斷；非法或過長標籤回退「確定」，禁止 Enter 送出時仍優先換行。`customEditorActionMatchesItsCaption`、`customActionIsDrawnAndAnnouncedInsteadOfSearch` 原失敗，修後 Canvas、無障礙標籤與動作一致。篩選 154/154、退出 0，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3，未實測 TalkBack。

### 31.0（301）檢查點：100 / 1,000

100 `OrbitIME.settle` 原只選一次，自動分詞重選前詞後恢復的 `ㄇ` 被清掉。`settlingReselectionKeepsRestoredReadingBeforeDigit` 原「中文們1」變「中文1」，`refusedRestoredReadingDoesNotSubmitOrDuplicateFirstWord` 原提前搜尋一次。改為依序處理仍有候選的組字，拒寫則停下供重試，不重複前詞；`playSubmitIncludesRestoredReadingOnce` 驗證 Play 草稿只送一次。

## 第二階段報告：051–100（10%，尚餘 900 項）

26.8（259）→ 31.0（301）。依主因只計一次：鍵盤與輸入 17（056–057、062–063、067、069–071、073–076、086–089、100）；語音及設定 14（051–053、058–061、066、077、081–084、094）；配對與傳輸 11（054–055、072、078–080、091–093、097–098）；介面與無障礙 6（064–065、090、095–096、099）；效能 2（068、085）。

- `testDebugUnitTest` 退出 0，195 → 266 通過，零失敗及跳過（起點 25.5 為 128）。百詞 100/100，780 次移動、360 次確認，共 1,140 次，與起點相同。另測台灣網域首選省一次右移。
- 068 主機 JDK 17 注音查詢配置量減少 16.68%，未證明更快；085 主機 JDK 21 學習排序配置量減少 29.82%，比對 172,621 筆鍵值及 37 組排名一致。不同工作量，不加總、不推論實機延遲。
- 兩端原簽章、版本及 SHA-256 已核對。`build/OrbitTV-31.0.apk`：`af4d0dc6e491001c2f093f6e0cfd844c52be6282580737401bf130a0751068ae`；`mobile-app/build/OrbitPhone-31.0.apk`：`23738d15601b78595a3efb5ab065fade968154a7773e92bf429a032edd77856b`。
- 31.0 未部署。MAX1 唯讀確認 25.3、預設 Orbit；SK1 本階段最後覆蓋安裝 29.3，休眠中未試打。未驗證 31.0 的實機掃碼、真人語音、真實模型、TalkBack、磁碟故障與長時間漫遊。未提交。

### 31.1（302）檢查點：101 / 1,000

101 `heldHorizontalRepeatCannotChangeNewPageSelection` 持續向右後翻頁，原選到「艾」而非「怡」。`OrbitIME.onKeyDown` 在編輯鍵接手時停止舊連移，翻頁前長按仍有效。篩選 102/102、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 31.2（303）檢查點：102 / 1,000

102 `pendingBackCannotEraseVoiceResult` 原先按住返回後啟動語音，舊長按將回填的「電影」刪成「電」。`OrbitIME.beginVoice` 與編輯鍵共用 `consumePendingBack`，保留回填且新返回仍能取消錄音。語音替身，篩選 125/125、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 31.3（304）檢查點：103 / 1,000

103 `touchCannotRetargetHeldConfirm`、`accessibleClickCannotRetargetHeldConfirm` 原按住確認後點「5」，放開變「55」。`Board` 有效觸控或無障礙點擊呼叫 `OrbitIME.beginDirectInput`，取消舊確認、連移及待退格，保留按鍵放開事件。現在只輸入「5」，重新按確認才輸入第二次。完整回歸 270/270、退出 0，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3。雙端原簽章驗證通過，`mobile-app/build/OrbitPhone-31.3.apk` SHA-256 `f8e3efa12331ca464a20ab1cce058701da276cb63ff502a1d0057c6792222d34`。

SK1 由 29.3 原簽章覆蓋安裝至 31.3，`pm install -r -S 2417894` 退出 0、Success。首次安裝時間 2026-12-20 02:45:34 未變，預設 Orbit，實機和 `build/OrbitTV-31.3.apk` SHA-256 同為 `147c2d306c00decacc4ad40768024bea4887e2c33910e87cb020499af2e803c3`。裝置休眠，未驗證重新綁定或試打。

### 31.4（305）檢查點：104 / 1,000

104 `completionPreservesReportedSelectionWhenContentUnavailable` 編輯器回報選取範圍但不提供選取文字時，原本補字將「You保留」覆蓋為「YouTube」。`OrbitIME.select` 對非草稿英文補字核對已知選取狀態，保留原文、解除選取後可重新補字。篩選 95/95、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 31.5（306）檢查點：105 / 1,000

105 `cursorRoundTripCannotReviveReselection` 原游標移開再折返後重選仍刪掉「五百」。`OrbitIME.onUpdateSelection` 在編輯器回報離開詞尾時撤銷重選，正常送字確認與 Play 草稿不受影響，另以 `externalSelectionDoesNotInvalidatePlayDraftReselection` 驗證。篩選 102/102、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 31.6（307）檢查點：106 / 1,000

106 `phoneInsertCannotSplitEmojiAtCollapsedCursor` 原外部游標落在「甲🌺乙」的代理對中央，手機送字仍回 OK。`OrbitIME.safeSelection` 對空選取核對前一個 UTF-16 單位，前文不可讀時檢查後文，拒絕拆字且兩側均可重試。另測 `phoneInsertChecksFollowingUnitWhenPrefixIsUnavailable`。前後文均不可用時維持原行為。篩選 99/99、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 31.7（308）檢查點：107 / 1,000

107 `cancelledRenameCannotOverwriteNewerAlias` 模擬取消改名後的延遲儲存，原把「書房」改回「客廳」。手機 `Home.rename` 只接受前景且仍顯示的視窗操作；41 字名稱被拒後可於同一視窗修正再儲存。篩選 71/71、退出 0，百詞 100/100、1,140 次操作。未實機操作。

### 31.8（309）檢查點：108 / 1,000

108 `failedAddKeepsExistingTvAndDraft` 模擬手機新增電視儲存失敗，原有連線授權變 null、草稿隱藏。手機 `Home.finishJoin` 將兩端儲存失敗及交換失敗統一回復至原電視，保留草稿及重新連線入口，不自動送字；`failedFirstPairDoesNotEnableInput` 確認首次失敗仍需掃碼。合成回覆，未實測磁碟故障或舊授權已被撤銷時的實機重連。完整 278/278、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3。

雙端已驗簽。`build/OrbitTV-31.8.apk` SHA-256 `f18c8d38eb9ffe67db54655c537e4036b916bba8b862706da2cdcfa4c5695972`；`mobile-app/build/OrbitPhone-31.8.apk` SHA-256 `5f8b9e3dc17d7964e5257abfec0ee1a54d56bd1e037e7d42d57616b82d36ccb0`。

SK1 從 31.3 以 `pm install -r -S 2417894` 覆蓋升級，退出 0、Success。讀回 31.8，base.apk 雜湊與上列電視版一致，首次安裝時間及預設 Orbit 未變。裝置仍休眠，未試打。

### 31.9（310）檢查點：109 / 1,000

109 `profileImportRejectsTrailingDocumentsButPreservesStoredProfiles` 原匯入兩份串接設定只採第一份。`VoiceProfile` 新匯入、保存時檢查完整文件，拒絕第二份、尾端 NUL 及雜字，放行 JSON 空白，保留舊設定讀取行為。篩選 79/79、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未連模型或部署。

### 32.0（311）檢查點：110 / 1,000

110 `changedDraftSelectionCancelsBeforeTranscription` 原錄音期間移動游標後放開仍呼叫一次 stop。手機 `Home.finishVoice` 在觸控放開或點擊結束時核對草稿範圍，改變則取消，原位仍可轉寫。替身驗證，未收音或傳送。篩選 73/73、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3。原簽章 `build/OrbitTV-32.0.apk` SHA-256 `234b14c2fb0adb25b39a26ae1416f31246d3b1741eac1b587ed6d96fb4b9b37b`；`mobile-app/build/OrbitPhone-32.0.apk` SHA-256 `3b1bca4da625dda707ecd7b0a7ceb7db23b05f39b47ec3b63f2e847af8ac5ad0`。

### 32.1（312）檢查點：111 / 1,000

111 `cancelledTvRevokeCannotDeleteCurrentPair` 原配對未換、電視撤銷確認已取消時，延遲確認仍撤銷並關頁。`PairScreen.confirm` 核對視窗是否仍顯示，正常撤銷與換配對測試亦通過。完整 281/281、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未操作實機授權。原簽章 `build/OrbitTV-32.1.apk` SHA-256 `9323458b7d8755d2bbbc138e5ecfd6f7f3d2bef48c9b9987b45ef77cbdf22864`；`mobile-app/build/OrbitPhone-32.1.apk` SHA-256 `4aa531e2541af4d43d81c0f747177ee85370b8f4ea36cffb223fc3b376cf24c8`。

### 32.2（313）檢查點：112 / 1,000

112 `lostPairReplyKeepsSavedAuthorizationVisible` 模擬電視已保存授權但回覆失敗，原記憶體授權為空、重開才恢復。`Remote.finishPairing` 使用已保存的授權，`PairScreen.unavailable` 提示「手機接收未確認」，重配需確認。篩選 74/74、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未實機斷網或部署。

### 32.3（314）檢查點：113 / 1,000

113 `identicalTvLabelsRemainDistinctAcrossPickerRenameAndReplacement` 兩筆同名同址電視在切換、管理及更新配對時無法分辨。手機 `Home.displayName` 依原順序編號，不寫回別名。首輪 76/76；`generatedNumbersNeverShadowOriginalTvNames` 補測原有「TV（1）」和「TV（3）」發生碰撞，改為跳過同址已用名稱，合併計一次。完整 284/284、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未實機配對。

原簽章 `build/OrbitTV-32.3.apk` SHA-256 `0c4ea60756d293a881af7601500b24a11ea412982082136723ca82d1012d3e1d`；`mobile-app/build/OrbitPhone-32.3.apk` SHA-256 `0edbda66f38fafca083c5e0fd0ab0e87071da87a7ece1a63c1a067611f93250b`。

### 32.4（315）：114 / 1,000

114 `changedHostCannotInheritPreviousDomainEnding` 外部把 `site.com` 改為 `new-site` 後，句點首選原補成 `new-site.tw`。`OrbitIME.matchesTypedPrefix` 核對續接前文，現補成 `new-site.com`；正常 `.com.tw` 續接及私人欄位建議不讀前文通過。篩選 102/102、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3。SK1 由 31.8 覆蓋更新，首次安裝時間與預設輸入法不變，實機和 `build/OrbitTV-32.4.apk` SHA-256 同為 `757398a2b62ee78165bc1246def37cf2fa4dd18e7bfed2434b7562e139c57559`，未實機試打。

### 32.5（316）：115 / 1,000

115 `OrbitIME.eraseText` 共用退格前文判斷，不再把無資料轉成字串「null」。`backspaceUsesOnePrefixSnapshot` 一般英文退格讀取 2 → 1 次，`unavailablePrefixCannotMatchLiteralNullOnBackspace` 外部改字後原殘留 `nul`，現清空候選；長查詢不可用時仍可用短查詢判斷行首。篩選 142/142、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未量測實機延遲。

### 32.6（317）檢查點：116 / 1,000

116 `collapseAtClippedLeftEdgeRejectsLowSurrogate`、`collapseAtClippedRightEdgeRejectsHighSurrogate` 編輯器視窗只提供半個表情時，往截斷處收合原均回 EDITED。`OrbitIME.moveCursor` 依收合方向檢查選取內的端點，拒絕危險方向，另一端正常。完整 291/291、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

雙端原簽章 SHA-256（檔案）：`build/OrbitTV-32.6.apk` `dfd969153282b7e66d600cfd0f277929f6ae5a97cf31d92736b33209e28e12c2`；`mobile-app/build/OrbitPhone-32.6.apk` `6040efe0688a385de8b4082d702ee68d12198bc8c9601687d578d8800799065d`。

### 32.7（318）：117 / 1,000

117 `collapsedSelectionCanBeEditedBeforeCallback` 和 `collapsedSelectionAcceptsPhoneTextBeforeCallback` 原收合後立即退格、手機送字均回 FAILED；`ignoredCollapseCannotExposeHiddenSelectionToReplacement` 原未收合卻回 EDITED。`OrbitIME.moveCursor` 在非私人欄位仍有選取紀錄時核實絕對位置再解除保護。篩選 147/147、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3；非同步編輯器若未即時更新位置，仍可能回 FAILED。

118 測試環境修正（不改 APK）：`tests/build.gradle` 原把正式 targetSdk 34 覆寫為 30，僅移除設定又變成 26。明訂 34 後，測試 debug 合併及封裝 manifest 和雙端正式 manifest 皆為 34。保留 Robolectric API 30 執行環境，完整 294/294、退出 0，百詞 100/100、1,140 次操作。非 Android 14 系統實測。

### 32.8（319）：119 / 1,000

119 `transientSystemMuteCannotUploadPartialSpeech` 模擬中途系統靜音、放開前恢復，原辨識呼叫 1 次，現 0 次，下次正常辨識 1 次。`SpeechInput` API 29 起按已保留音訊間隔抽查，仍檢查結束狀態；兩次檢查間短暫靜音可能漏過。篩選 122/122、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未實錄、未部署。

原簽章 `build/OrbitTV-32.8.apk` SHA-256 `eabd60f6adc774d166a07462d8a9d9695989cb9a37d882c5d5f7b535bf607af9`；`mobile-app/build/OrbitPhone-32.8.apk` SHA-256 `64c9ef9aea9531a46dc3ea08ede9ea6998e8a247399bf91a0460f5e8c8a49889`。

### 32.9（320）：120 / 1,000

120 `voiceCannotOverwriteSelectionChangedBeforeCallback` 原將「保留原文」改成「電影原文」；`tvVoiceRejectsBrokenSelectionBeforeRecording` 原半個表情也能錄音。`OrbitIME.beginVoice` 核對選取與字元邊界。首輪 297/297，補測 `voiceCannotFollowIdenticalTextToAnotherPosition` 仍把「甲乙甲乙」改成「甲乙新」，加驗絕對位置後全套 298/298、退出 0，百詞 100/100、1,140 次操作。若沒有位置也沒有選取回呼，只能核對選取內容。MAX1 唯讀 25.3，未實錄或部署。

原簽章 `build/OrbitTV-32.9.apk` SHA-256 `175348c67af7463a9e3fa26437755f3e7ab62ff1a2861d8a2f92b1abfde1ede7`；`mobile-app/build/OrbitPhone-32.9.apk` SHA-256 `5e1e2cd06a3ce009c6cfb47ac5d304b5d52bab0edc5d1c59d5b3acc93516e571`。

### 33.0（321）：121 / 1,000

121 `heldPhysicalDeleteCannotEraseIncomingPhoneText` 原實體退格連發間仍接收手機文字並回 OK。`OrbitIME` 首次刪除前登記持有者，推播 BUSY，釋放或取消後推播 READY。`secondRemoteCannotTakeOverHeldDelete` 驗證第二支遙控器無法搶按或提前解鎖。篩選 156/156、退出 0，百詞 100/100、1,140 次操作。本機回環通訊；MAX1 唯讀 25.3，未部署。

### 33.1（322）：122 / 1,000

122 `delayedReleaseFromSameRemoteCannotSubmitNextRecording` 同裝置前一次語音鍵放開晚於重新按下，原提前停止新錄音一次。`OrbitIME.releaseVoiceKey` 略過按下時間早於目前操作的事件，新錄音正常放開才停止。篩選 126/126、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3；合成按鍵，未實錄，無時間資訊的廣播仍按原流程。

### 33.2（323）：123 / 1,000

123 `invisibleDestinationFallsBackToPackage`、`destinationTrimsBeforeCounting64CodePoints` 原全形空白遮蔽目的地名稱並擠掉第 64 字。`OrbitIME.describeEditor` 與 `Invite.displayName` 共用清理規則，空白 App 名稱回退套件名；目的地上限 64、電視名上限 40。完整 303/303、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

原簽章 `build/OrbitTV-33.2.apk` SHA-256 `884398516ed8ec84abf93cd17d02515bff32084baaa1b6f1e097f8f4b161a4d6`；`mobile-app/build/OrbitPhone-33.2.apk` SHA-256 `450118bc242458aa5f405b7971a2d55b37384191bbc76ecbb12b1b55b8e1ab24`。

### 33.3（324）：124 / 1,000

124 `explicitErrorEventCannotCompletePartialPolish`、`streamErrorKeepsEntireOriginal` 原 `event: error` 搭配空候選再接 `[DONE]`，結果「半句」取代「測試」。`VoiceApi.readPolish` 現收到明確錯誤事件即中止，沿用完整原文及提示。篩選 145/145、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3；離線替身，未連線模型或部署。

### 33.4（325）：125 / 1,000

125 `failedDocumentCloseCannotLeaveSaveEnabled` 文件關閉失敗時原同時提示匯入錯誤並允許儲存。`VoiceSetup` 待關檔成功才設定摘要、待存內容及按鈕；失敗保持停用、重選正常恢復。完整 306/306、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，合成文件，未部署。

原簽章 `build/OrbitTV-33.4.apk` SHA-256 `d978fae74deb10bb48f8ffd9ab01e228cb48a45207e50cd3478de1e6228a2518`；`mobile-app/build/OrbitPhone-33.4.apk` SHA-256 `020834c4417fc67afa81bab09c92ae2e2386a14f912817c4d0a01f1ce377bbbb`。

### 33.5（326）：126 / 1,000

126 `English.suggest` 長前綴不再預留 48 格。`EnglishComparison --long` JDK 21.0.13.1、512 MiB、4 輪預熱、3 輪量測，96,742 組含 59,933 組空結果，候選總數 160,106；每輪配置 26,777,608 → 9,528,152 B（−64.42%）。不帶參數 102,141 組完整輸出前後 SHA-256 同為 `85b883e302a2e59e7fce0da3e5f0413f3ea8cd7349e916a85a9df4c4192623d8`。篩選 151/151、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未量實機延遲。

### 33.6（327）：127 / 1,000

127 `previousBoardCannotClickIntoReplacementEditor` 與 `previousBoardCannotReleaseTouchIntoReplacementEditor` 原舊鍵盤點擊或抬指使新欄位收到 `q`。`Board.acceptsInput` 核對目前實例、工作階段與可見性。首輪 187/188（退出 1），測試誤以為重建會切回注音；依已保留的英文偏好驗證新 `q`，再切注音驗證 `ㄅ`，單獨重跑 1/1（退出 0）。MAX1 唯讀 25.3；合成事件，未實測 TalkBack。

### 33.7（328）：128 / 1,000

128 `emptyGridSlotCannotConsumePendingConfirm` 25 個候選的第二頁只有一格，原點第二格後放開遙控器確認得到空字串。`Board.gridHit` 先核對該頁有對應候選才讓觸控接管，現提交「末」並收合。完整 309/309、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

原簽章 `build/OrbitTV-33.7.apk` SHA-256 `ece73a9fb79f5d7068ac7bf868a0277928343d66c0e6fec4de95c9394336759f`；`mobile-app/build/OrbitPhone-33.7.apk` SHA-256 `a3f4787b691ca125f45c0c1452db9a5a6d8e2265fc4938065ea0b21fbf274184`。

### 33.8（329）：129 / 1,000

129 `heldConfirmDoesNotActivateReplacementBoard`、`replacementBoardDoesNotInheritAutoMove` 同欄位重建鍵盤後，原舊確認輸入「ㄅ」、舊連移將「ㄅ」移到「ㄉ」。`onCreateInputView` 替換前解除舊實體按鍵與排程，保留同欄組字及首選，新按鍵正常。篩選 192/192、退出 0；MAX1 唯讀 25.3，未部署。

33.9（330）補驗 088，不另計次：`refusedStandardSearchReportsRetryWithoutRepeatingPlayDraft` 標準搜尋被拒絕時原未提示重試，現檢查具體動作結果，第二次只重試搜尋，保留 `123` 不重送。篩選 158/158、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 34.0（331）：130 / 1,000

130 `cancelledPickerCannotOfferToRemoveTv`、`cancelledReplacementCannotStartPairing` 取消清單後，延遲點選原可再開移除提示或啟動更新配對。`Home.canChoose` 只接受前景、仍顯示且非送出或配對中的清單。正常選擇、管理別名、草稿保留及更新配對替身通過。完整 315/315、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

原簽章 `build/OrbitTV-34.0.apk` SHA-256 `1b84bc36c0dc92d5425193a2d31519c616c52b4419b719cdddd6eb2a5f83671c`；`mobile-app/build/OrbitPhone-34.0.apk` SHA-256 `5ab34d07e7a4da42d9df3c9b10b1828e70730a84174104f175d24ce3d6fe2bda`。

### 34.1（332）：131 / 1,000

131 `revokedTvCannotRestartDiscoveryAfterResume` 一般離線後恢復連線 1 次，明確撤銷後再回前景原累計 2 次，現仍為 1 次。`Home` 在本次 Activity 內按電視 ID 保留撤銷狀態，不刪除配對與草稿；`revokedTvCanReconnectAfterReplacementIsSaved` 更新失敗不重連，成功重配同 ID 或切換其他電視可連。篩選 85/85、退出 0，離線替身，未跨程序持久化或實機部署。

### 34.2（333）：132 / 1,000

132 `Words` 雙音和聲調索引改用固定 37×41 位置，避免載入時逐筆建立整數鍵。JDK 21、640 MiB `AllocationProbe --load` 兩輪預熱、三輪中位數 33,336,592 → 30,328,488 B（−9.02%），未推論裝置延遲。`LookupComparison --pairs` 8,629 組前後 SHA-256 同為 `ea72280841f96f078c4ffc9ffe48bc93f7bda6a2871991f562a19d31fa14afe8`，`TestWords` 172,621 筆及續詞 4,308 筆通過。完整 317/317、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

原簽章 `build/OrbitTV-34.2.apk` SHA-256 `1686f31a3f9b1f48a7458bfb681ae7249ff4b985696f67fd880bfffd26396398`；`mobile-app/build/OrbitPhone-34.2.apk` SHA-256 `36ccc14e2030809699d227236183630048a7b3bc13b3711d4e0cad332a1ceb1d`。

### 34.3（334）：133 / 1,000

133 `OrbitIME` 滿 512 筆後選新詞再重選，原本遺失被淘汰的 2 次紀錄，只剩 511 筆。現在成功重選時同次寫入復原，刪除被拒可重試，已清除或更新的舊值不覆寫。`reselectRestoresEvictedLearningEntry` 修正前失敗，修正後含 `reselectNeverRestoresClearedOrUpdatedHistory` 篩選 160/160，退出 0，百詞 100/100、1,140 次操作。

SK1 v32.4 → v34.3，`pm install -r` 成功，首次安裝時間與預設輸入法未變，安裝檔與原簽章 `build/OrbitTV-34.3.apk` SHA-256 同為 `9a94785f5954123bf11fcfd3a4c1a037b2c964bc3c9b4ac6ecba35b6e1cbc26d`。休眠未試打。

### 34.4（335）：134 / 1,000

134 `typingAfterReselectionContinuesPendingInitialInOrder` 輸入「ㄓㄨㄥㄨㄣㄇ」後重選、收合、接「ㄠ」，原先只剩「ㄠ」。`OrbitIME.phonetic` 自動斷詞時依序接回「ㄇㄠ」，成功才消耗暫存音；驗證拒絕後重試、再次重選和選完無殘音。篩選 161/161，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 34.5（336）：135 / 1,000

135 `backspaceRejectsCursorInsideEmojiBeforeLegacyFallback` 手機在「甲🌺乙」代理對中間退格，舊編輯器原收到模擬按鍵、回 UNKNOWN。`OrbitIME.safeCursor` 共用插入及刪除的邊界檢查，危險位置回 FAILED 且原文不變，正常位置仍支援退格鍵。密碼欄維持不讀取；一般欄位若前後文皆不可讀仍無法判別。完整 321/321，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

原簽章 `build/OrbitTV-34.5.apk` SHA-256 `949c15b5cbd1bb584d4d367348721d6b81991de38952e1b09013d3f1cf8d645a`；`mobile-app/build/OrbitPhone-34.5.apk` SHA-256 `96be647ec8e1fadd05eee3f02e96ae5506d4ecc17649125100493fa390c0a38e`。

### 34.6（337）：136 / 1,000

136 `reconnectWhenSameDefaultNetworkReturns` 同一預設網路失去、恢復時原只通知一次，`Home.checkTarget` 區分首次可用與失聯復原，現在各通知一次，重複通知不重連。手機 UI、連線、電視接收 87/87，退出 0。`networkChangeReconnectsImmediately` 本機迴路 2.12 ms；回呼為模擬，未實測 Wi-Fi 斷線。

### 34.7（338）：137 / 1,000

137 `qrCameraUsesSharedResolutionInEitherOrientation` 預覽與解碼均支援 1080×1920 時原回 null。`Scan.commonSize` 以長短邊判斷 1920×1080 上限，兩種方向都優先選擇長邊接近 1280 的共用尺寸。`portraitCameraDecodesTvInviteWithRowPadding` 從 720×1280、列距 736 的合成影像正確讀回電視配對碼。篩選 89/89、退出 0，未實測手機相機。

### 34.8（339）：138 / 1,000

138 `homeReadsPairListOnceBeforeOpeningSelectedTv` 手機首頁載入一筆缺連線資料的合成配對時，清單 JSON 讀取 4 → 2 次。`Home.reload` 共用 `PairStore.listOrNull` 的清單做可讀性判斷、顯示及選擇，再獨立取連線資料；錯誤提示、損壞保護及舊版遷移回歸 90/90，退出 0。未推論實機啟動時間。

### 34.9（340）：139 / 1,000

139 `diagnosticReportsCapturedRouteNotDeviceAfterRelease` 最後資料來自遙控器 #7，原報告卻顯示放開後的內建 #9。`SpeechInput` 即時診斷、結束報告及摘要使用最後一次非空讀取的已檢查路由，保留失聯和靜音防護。篩選 135/135，退出 0，百詞 100/100、1,140 次操作。離線替身，MAX1 唯讀 25.3，未實錄、上傳或部署。

### 35.0（341）：140 / 1,000

140 `joinedErrorInOneEventKeepsEntireOriginal` 同一潤稿事件串接錯誤物件，原用「半句」取代原稿「測試」。`VoiceApi.replyObject` 讓轉寫及潤稿拒絕物件後的額外資料；保留合法空白、多行 JSON，潤稿失敗交付原文並提示。完整 328/328，退出 0，百詞 100/100、1,140 次操作。離線合成回應，MAX1 唯讀 25.3，未連外或部署。

原簽章 `build/OrbitTV-35.0.apk` SHA-256 `5e52a1ea6f16d45930e0c35d0f68014c7180db6ce7f5a43d309f779aa1f6fe5b`；`mobile-app/build/OrbitPhone-35.0.apk` SHA-256 `22ffb155f482009e4a8acda22803fab77b9c74b637ae7c55910738bdf39cff3f`。

### 35.1（342）：141 / 1,000

141 `cancelledModeSelectionCannotOptIntoPolish` 模擬舊選單取消後的延遲選取，原將快速辨識改為智慧潤稿。`VoiceSetup` 僅允許目前顯示的選單變更模式，防重開，頁面停止時關閉；正常選取仍生效。篩選 137/137、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未實機模擬延遲事件或上傳音訊。

### 35.2（343）：142 / 1,000

142 `ignoredSecondMicKeyCannotRelabelActiveDiagnostic` 按住 F5 時另一顆 ASSIST 被忽略但標籤誤改為 219。`VoiceSetup.testKey` 接受按下後才更新實體鍵名稱，保留廣播顯示及原鍵放開結束。篩選 138/138，退出 0，百詞 100/100、1,140 次操作。模擬按鍵，MAX1 唯讀 25.3，未實機測音。

### 35.3（344）：143 / 1,000

143 `learningTogglePreservesPlayDraftButNotAcrossPrivacyChange` 同一 Google Play 搜尋欄重啟、僅切換學習偏好時，草稿「12」原被清空。`OrbitIME.onStartInputView` 保留草稿、游標 1 和「ㄅㄉ」，依偏好重排候選並取消舊操作；私人欄位切換仍清空。篩選 199/199，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未實機操作 Play。

35.4（345）補驗 086，不另計次：`partialWindowRejectsOnlyContradictoryCompletionEvidence` 原在前文僅顯示「!」時仍接受「You」的舊補字，現比對可見字尾及絕對游標位置，保留相符且長度足夠時的補字。完整 332/332，退出 0，百詞 100/100、1,140 次操作；MAX1 唯讀 25.3，未部署。

原簽章 `build/OrbitTV-35.4.apk` SHA-256 `94bf60c5dbd7a347e904b228cce5cec62521f6100965b2ef172bf6fcb7a33a36`；`mobile-app/build/OrbitPhone-35.4.apk` SHA-256 `331044cbda8ed6f5ba73e47a2e1917b01df03867b2ea569a2a8a8b6709225bcf`。

### 35.5（346）：144 / 1,000

144 `reusedBoardBackspaceCannotDeleteFromAnotherField` 同一 Board 換欄但節點同名同位置，舊退格原使新欄「保留」變「保」。`clearSession` 移除上一欄的無障礙節點，同欄重啟仍沿用按鈕，新欄新按鈕正常。與 127 的舊 Board 實例不同。篩選 201/201，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未實測 TalkBack。

### 35.6（347）：145 / 1,000

145 `finishedInputViewCannotInterceptNewEditingKeys` 輸入已結束、視窗仍顯示時，新按退格及數字 2 原使「保留」變「保2」。`onKeyDown` 現只在有效階段由 Orbit 處理，重啟後操作正常。非 070 的跨欄連發。篩選 202/202、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未實機模擬視窗時序。

### 35.7（348）：146 / 1,000

146 `Words.rank` 單筆命中直接移位，第二筆才建表排序。`LearningProbe` JDK 21.0.13.1、512 MiB，37 注音、3,918 候選、34 紀錄，每批 100 輪，預熱 4 批再量 3 批。每批配置 22,396,000 → 20,553,600 B（−8.23%），校驗值同為 −1642295296，172,621 鍵及 185 組獨立排序一致，未推論實機速度。完整 334/334，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

原簽章 `build/OrbitTV-35.7.apk` SHA-256 `024fcf9acf7d6290715253c12840d3d21d9d0bc0a4d65922a2935a2ac8a863a7`；`mobile-app/build/OrbitPhone-35.7.apk` SHA-256 `0993c1dd5424ed79015f70c4948de4c93e7d51902ef33429051f955e4af79363`。

### 35.8（349）：147 / 1,000

147 `identicalMicLabelsExposeCurrentRouteWithoutPersistingPort` 同名 USB 麥克風選單原無法對照診斷路由，現顯示 #2、#7，不顯示地址，不保存暫時編號。換為 #90 後仍選對音源，完全相同識別值顯示警告並維持拒絕使用。篩選 139/139，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3；測試為模擬音源與 Android 選單資料，未實測同名硬體或螢幕呈現。

### 35.9（350）→ 36.0（351）：148 / 1,000

148 `heldTouchBackspaceCannotEraseIncomingPhoneText` 手指按退格、手機送「新字」再抬起，原「原字」變「原字新」。`Board` 將觸控退格狀態通知手機，期間回 BUSY，放開、取消、滑出均恢復。35.9 篩選 256/257，退出 1，觸控 45/45、百詞 100/100、1,140 次操作；唯一失敗是 137 直式 QR 隨機碼 ChecksumException。

36.0 補驗 137，不另計：種子 137 的樣本索引 47 重現 NotFoundException（與原隨機例外不同）。`Scan.readQR` 一般偵測失敗時同圖改用純圖取樣。保留隨機測試，追加 64 組固定資料全部解碼一致，配對與連線回歸 90/90，退出 0。未保留原隨機碼，無法逐碼重播；MAX1 唯讀 25.3，未部署、未實測相機。

### 36.1（352）：149 / 1,000

149 `missingRemoteReleaseCannotBlockSystemMicAfterTimeout` F5 啟動逾時未收到放開，系統麥克風按鈕取得焦點卻不能重試。`VoiceSetup` 以測音是否進行中判斷互斥，不讓殘留鍵阻止重試。原第 390 行失敗，現重試成功，舊 F5 放開不打斷。篩選 140/140、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，模擬時鐘及音源。

### 36.2（353）：150 / 1,000

150 `staleReleaseCannotOverwritePulseCalibration` 原診斷頁在 500 ms 按下 F5，舊按鍵（100 ms 按下、1800 ms 放開）會覆寫已記住的單次觸發模式。`VoiceSetup.testKey` 比對按下時間，保留無時間戳的廣播處理。原第 380 行失敗，現舊訊號不改模式，真正長按三秒後仍可校準。不同於 122 的鍵盤送出，此處驗證診斷設定持久化。

### 第三階段報告：101–150

31.0（301）→ 36.2（353），進度 15%，尚餘 850。依主因統計：鍵盤與輸入 21（101–106、114–117、121、127–129、133–135、143–145、148），語音及設定 14（109–110、119–120、122、124–125、139–142、147、149–150），配對與連線 9（107–108、111–113、130–131、136–137），顯示 1（123），效能 4（126、132、138、146），測試環境 1（118）。掃碼補驗不重計。

- `testDebugUnitTest` 退出 0，266 → 338 全數通過，無跳過。百詞 100/100，780 移動、360 確認，共 1,140 次，與起點相同。
- 本機長前綴配置量 −64.42%、詞庫載入 −9.02%、學習排序 −8.23%，手機首頁合成配對清單讀取 4 → 2 次。不同工作量不可加總，未量實機延遲。
- 建置及原簽章驗證退出 0。SHA-256：`build/OrbitTV-36.2.apk` 為 `36ba0153b32d6dcc7c1b966dbea991fe39a000cbc677a0432cd828fdf98e76ab`；`mobile-app/build/OrbitPhone-36.2.apk` 為 `e06dbfd19d2221f53864ddad0f6277a245f34ff2199bd0a59c707295598ea5d1`。
- MAX1 唯讀 25.3。未實測手機相機、真人語音、遠端模型、同名麥克風及網路漫遊。全庫 `git diff --check` 報 `tests/TestWords.java` 混合行尾，本輪檔案檢查通過。
- UGOOS SK1（Android 14）34.3 → 36.2，`pm install -r -S 2421990` 退出 0、Success。讀回版本碼 353，裝置 base.apk SHA-256 與電視版一致。首次安裝時間 2026-12-20 02:45:34 未變，Orbit 仍已啟用且為預設輸入法。裝置休眠，未喚醒試打。

### 36.3（354）：151 / 1,000

151 `mixedStreamCannotReturnOnlyFirstCharacter` 混合格式回應先送增量「測」，再用完整訊息送「測試。」與結束標記，原稿「測試」原被截成「測」。`VoiceApi.readPolish` 拒絕主候選混入整段訊息，由 `SpeechInput` 保留原稿。單獨結束標記及其他候選的完整訊息仍相容。篩選 163/163、退出 0，百詞 100/100、1,140 次操作。合成串流，未連外；MAX1 唯讀 25.3，SK1 36.2。

### 36.4（355）：152 / 1,000

152 `diagnosticRemembersTransientMuteOnlyForCurrentCapture` 本機測音第 3–6 次讀取遭系統靜音、結束時已恢復，原仍報收到有效聲音。`SpeechInput` 依已讀取量抽查，記住單次測音的靜音狀態，提示重試；下次正常測音不受影響。與 119 的連線上傳防護不同，這裡不保存音訊。篩選 143/143、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3；合成音源，API 29 以下無此狀態，短於抽查間隔的靜音可能漏過。

### 36.5（356）：153 / 1,000

153 `originalTvReadyCannotHideFailedPairing` 新增失敗、原電視首次就緒後原只剩位置確認。`Home` 保留仍在顯示的配對錯誤，併列位置提醒和既有送達警告，不影響草稿或下一次換欄。`scannerErrorSurvivesReadyWithoutReplacingDeliveryWarning` 涵蓋相機錯誤及無效配對碼。篩選 93/93、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3；模擬首頁文字，未實測手機畫面。

### 36.6（357）：154 / 1,000

154 `repeatedOffBacksOffUntilEditorReturns` 連續 CHECK 收到 OFF，`Link.dial` 原先重設失敗次數，間隔 103、102 ms。現在於重設前處理 OFF，實測 102、203、402 ms，第四次取得 READY。網路切換 3.51 ms、重新探索 106.50 ms、同欄重試取得回條 104.96 ms。篩選 94/94、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3；本機環回與區網測試，未量實機耗電。

### 36.7（358）：155 / 1,000

155 `offReceiptRetiresOnlyItsOwnEditor` 既有連線收到操作 OFF 回條但沒有狀態推送時，原仍保留就緒。`Link.finish` 先清除已結算請求，再依欄位處理關閉，避免重複結算。舊欄回條不關閉新欄；當前欄位回條觸發 OFF、原連線 EOF、再送回 STALE。篩選 95/95、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，本機環回，未部署。

### 36.8（359）：156 / 1,000

156 `discoveredHostSurvivesTransientPairListFailure` 清單暫時不可讀後恢復，原仍保存舊地址 10.0.0.2。`Home.showState` 改比對已存地址，先用 10.0.0.1 連線，寫入成功才重載清單。驗證兩台仍在，下一次 READY 補存 A，B 與密封資料未變。篩選 96/96、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3；合成清單故障，未實機換址。

### 36.9（360）：157 / 1,000

157 `directInputCannotSplitEmoji` 遙控器數字原插進「甲🌺乙」的代理對中間。`OrbitIME.commitAtCursor` 讓一般輸入、換行和 Play 草稿送出共用既有邊界檢查，私人欄位不增加文字讀取。游標在表情中央及左右半選不寫入，整選後仍能替換為「甲1乙」。完整 347/347、退出 0，百詞 100/100、1,140 次操作，MAX1 唯讀 25.3。模擬編輯器，無法取得周邊文字時不能判定所有邊界。

雙端建置及原簽章驗證通過。SHA-256：`build/OrbitTV-36.9.apk` 為 `e539b9ab9b10220def2666478f1b6504f2059142eddc8bdcbf1578ff0ba13bd4`；`mobile-app/build/OrbitPhone-36.9.apk` 為 `07eba4a17c36c9f6e991a98249d5ca7d80adad8dc323cd4fb5ce58d72c86271f`。SK1 36.2 → 36.9，`pm install -r -S 2421990` 退出 0、Success，實機版本碼 360 及 APK 雜湊吻合，首次安裝時間與預設輸入法未變，仍休眠，未試打。

### 37.0（361）：158 / 1,000

158 `staleKeyCannotActivateOrRepeatCurrentPress` 同一遙控器的舊放開原使新確認提早輸入「ㄅ」。`OrbitIME` 保存初次按下快照，比對裝置與按下時間，拒絕舊放開、重複和長按事件，正常確認和連刪仍有效。篩選 205/205、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，合成按鍵，未部署。

37.1（362）補修 148，不另計：`openingGridDuringDeleteMustReleasePhoneAfterClose` 觸控退格期間展開選字，抬手被選字格接走，原收合後手機送字仍回 BUSY。`Board.openGrid` 先進入展開狀態，再取消原觸控，展開中仍 BUSY，收合及清除注音後回 OK，保留原文。篩選 206/206、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3；SK1 上的 36.9 未含此補修。

### 37.2（363）：159 / 1,000

159 `restartedConnectionCannotInheritDeleteGestures` 同欄位 ID、同 Board、更換輸入連線後，舊退格手勢原使「保留」變「保」。`OrbitIME.onStartInput` 在更換連線時取消按鍵及觸控，移除舊無障礙按鈕。舊操作無效，新退格正常，確認鍵放開不破壞「ㄅ」組字。篩選 207/207、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，模擬輸入連線，未部署。

### 37.3（364）：160 / 1,000

160 `Words.search` 最多 48 個不同補全詞改以清單暫存，避免二次配置雜湊節點。`repeatedCompletionsDoNotConsumeDistinctSlots` 驗證重音詞、精確字與截斷順序。`LookupComparison` 一般 1,472 組和 `--pairs` 含媒體 8,629 組前後 SHA-256 分別同為 `b98f67c517dc65ecc5f1e2c438b92d592bbfa9ceb4b1c4c73f7fbc38dcaf98f1`、`ea72280841f96f078c4ffc9ffe48bc93f7bda6a2871991f562a19d31fa14afe8`；`TestWords` 172,621 筆及續詞 4,308 筆通過。

JDK 21、512 MiB，`AllocationProbe` 一般配置中位數 4,369,272 → 3,811,032 B，首批耗時 46,212 → 51,687 µs；`--media` 首批耗時 43,565 → 50,875 µs。另交錯前後版本各三批，每批預熱兩輪再量三輪，媒體模式九次中位數 5,217,200 → 4,658,960 B（−10.70%）、44,367 → 44,114 µs，校驗值同為 30810。只主張配置下降，不推論裝置速度。完整 351/351，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 37.4（365）：161 / 1,000

161 `hiddenSelectionCannotBeOverwrittenByCompletion` 「you」後選取「保留」，`getSelectedText` 未提供選取文字但前綴吻合，原仍接受補全。`OrbitIME.select` 選取資訊缺失時也核對編輯器快照，拒絕覆寫，文字及選取位置 3–5 不變。篩選 209/209、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3；模擬欄位，若連快照都不提供則無法辨識所有隱藏選取。

### 37.5（366）：162 / 1,000

162 `reselectCannotDeleteMatchingTextFromAnotherConnection` 同欄重建後新編輯器原有「中文」，此時新按「重選」原會清空原文。`OrbitIME.onStartInput` 在換連線時清除非 Play 的重選紀錄，保留學習資料及 Play 本機草稿。測試確認新選字仍能重選，與 159 的跨連線手勢不同。篩選 210/210、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3；模擬連線，未部署。

### 37.6（367）：163 / 1,000

163 `staleSettingsDialogsCannotEraseOrBind` 設定頁停止後舊確認仍使學習次數從 5 變 0。`Customize` 停止時關閉視窗，清除紀錄、指定與清除麥克風鍵均核對當前視窗。舊事件保留紀錄、重新確認可清除、取消指定不綁定。篩選 211/211、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3。

SK1 36.9 → 37.6：`pm install -r -S 2421990` 退出 0、Success，版本碼 367。`build/OrbitTV-37.6.apk` 原簽章驗證通過，實機 SHA-256 同為 `043c4971fc1702dafe208c8f88ad50204c91ebd44dc6ead94767ffb41aa00e81`，首次安裝時間與預設輸入法未變，仍休眠，未試打。此輪只建置電視端。

### 37.7（368）：164 / 1,000

164 `customVoiceKeyNeedsConfirmationIsDeviceSpecificAndCanBeCleared` 同支遙控器 F8 新按下後收到前次放開訊號，原提早跳出指定確認框。`Customize.chooseMicKey` 記住按下時間，忽略較早的放開。新放開仍可確認、區分遙控器及清除。與錄音送出及診斷校準不同，此處不錄音。六組 237/237、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，實體按鍵未測。

### 37.8（369）：165 / 1,000

165 `TvRoutingTest` 取消後延遲操作仍把 USB Mic 變成系統預設、關閉搜尋接手或記住單次觸發，原 28 例中 3 例失敗。`TvVoiceSetup`、`RemoteSources` 關閉舊選單並檢查顯示狀態。三條路徑與離頁測試通過，保留正常切換。完整 `testDebugUnitTest` 357/357，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3；SK1 維持 37.6，未實錄。

雙端原簽章及版本確認通過，未部署。SHA-256：`build/OrbitTV-37.8.apk` 為 `da20e7b5435a40aac2e6e0108c96cd2f2e529b274a46e23a115ad479575fce13`；`mobile-app/build/OrbitPhone-37.8.apk` 為 `b57a95a8ef0ff952914492f37b8e0483e146f327822ada7aba5c4e105db171bc`。

### 37.9（370）：166 / 1,000

166 `dismissedDiagnosticCannotInterceptSearch`、`dismissedDiagnosticCannotStartFromBroadcast`、`cancelledOnlineConsentCannotReplaceLocalTest` 原三例全失敗：診斷已關閉但通知還未處理時仍攔截搜尋或啟動測音，取消的線上確認也能替換本機診斷。`VoiceSetup` 僅在診斷框顯示時接受外部事件，切換測試及離頁時撤銷舊確認。重新開啟及新確認正常。九組 301/301、退出 0，百詞 100/100、1,140 次操作。合成錄音工作佇列，未實錄或上傳；MAX1 唯讀 25.3，未部署。

### 38.0（371）：167 / 1,000

167 `missingDocumentCannotReusePreviousEndpointAndKeys` 選檔器回傳成功但缺少 Intent 或 URI 時，舊端點仍可儲存。`VoiceSetup.onActivityResult` 將無檔案的成功結果視為匯入錯誤，清空待存資料和兩個金鑰欄、停用儲存並提示重選。取消仍保留草稿，原有設定未改，重新選檔正常。九組 302/302、退出 0，百詞 100/100、1,140 次操作。合成文件；MAX1 唯讀 25.3，未部署。

### 38.1（372）：168 / 1,000

168 `renewMustConfirmSavedPairWhileReplyIsPending` 新授權已儲存、手機尚待回覆時，按重新產生原會直接清除授權。`Remote.key()` 供配對頁辨識待回覆的已核發授權，不提早啟動手機輸入服務。取消確認後原連線仍可完成回覆，記憶體與儲存資料一致。不同於 080 自動逾時及 112 回覆失敗。七組 271/271、退出 0，百詞 100/100、1,140 次操作。合成交錯；MAX1 唯讀 25.3，未變更實機配對。

### 38.2（373）：169 / 1,000

169 `sendDuringRevocationCannotLeavePhoneWaiting` 本機電視撤銷時送出原等不到 STALE。`Link` 排序入列與停止，拒收和停止前尚未處理的送出均回報未送出。`revokedUnsentDraftAllowsPairingAgain` 驗證草稿保留、掃碼恢復。七組首輪 270/273，三項首頁測試用 null 接收者模擬延遲回覆而失敗，補上離線接收者並斷言 STALE，保留原斷言；首頁與重連重跑 61/61、退出 0。百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未實機撤銷。

### 38.3（374）：170 / 1,000

170 `switchingLanguageCannotRetargetHeldTouch` 按住「ㄅ」用實體鍵切到英文後放開，原誤輸入 q。`Board.restoreFocus` 先取消舊觸控，放開維持空白、重新點按才輸入 q。完整 365/365、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3。模擬觸控及實體鍵，未部署。

雙端 38.3（374）建置及原簽章驗證通過。SHA-256：`build/OrbitTV-38.3.apk` 為 `7b157e5f71691677cca2d63a577c2f38dae20531a5caa52557febc152d727f83`；`mobile-app/build/OrbitPhone-38.3.apk` 為 `98c29df20b5983823393b69312b6481528d827b37327f8e3c829a8b7f1fafa83`。

### 38.4（375）：171 / 1,000

171 `backspaceRestoresDomainContinuationOnlyForMatchingHost` 輸入 `site.com.t` 後退格再選首項，原變成 `site.com.com`。`OrbitIME.suggestEnglish` 讓新輸入和退格共用網域前段核對，現在為 `site.com.tw`；外部換成 `new-site.t` 時退格後仍補 `new-site.com`。私人欄位不新增讀取。五組 214/214、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 38.5（376）：172 / 1,000

172 `diagnosticDeviceNameCannotInjectLinesOrSplitEmoji`、`microphoneLabelIsOneLineWithoutChangingRouteIdentity` 原診斷與選單保留換行或段落分隔，16、24 字元截斷處切開 🎤。`SpeechInput`、`RemoteSources` 重用 `Invite.cleanLabel`，診斷及新舊標籤維持單行、保留完整字元，裝置 ID 不變。九組 307/307、退出 0，百詞 100/100、1,140 次操作。合成音源；MAX1 唯讀 25.3，未部署。

### 38.6（377）：173 / 1,000

173 `localReleaseMustPrecedeRecordingLimit` 本機測音剛好 30,000 ms 放開原仍報正常有效聲音。`SpeechInput` 以辨識的 `releasedBeforeLimit` 判定結束原因，29,999 ms 正常、30,000 ms 顯示已達上限，兩者均保留未上傳提示。九組 308/308、退出 0，百詞 100/100、1,140 次操作。虛擬時鐘與合成錄音；MAX1 唯讀 25.3，未部署。

### 38.7（378）：174 / 1,000

174 `heldTouchDeleteCannotEraseLaterHardwareInput`、`heldTouchDeleteCannotEraseRemoteVoiceResult` 先按住觸控退格再用實體鍵輸入，放開手指原把「原5」刪成「原」、「電影」刪成「電」。`OrbitIME.onKeyDown` 和 `Board.resetVoiceInteraction` 在新操作接管時解除待執行退格，手機可回 READY，新退格仍能使用。兩入口合計一項。完整 371/371、退出 0，百詞 100/100、1,140 次操作。合成事件和語音替身；MAX1 唯讀 25.3，未部署。

### 38.8（379）：175 / 1,000

175 `releaseCancelsBeforeTranscriptionIfEditorMovedSilently`、`voiceCannotFollowIdenticalTextToAnotherPosition` 電視錄音時編輯器更換選取或移到相同文字的另一位置、未通知鍵盤，原手動結束仍呼叫一次 stop。`OrbitIME` 讓手動結束和回填共用欄位、連線、選取內容及可取得的游標位置核對。兩例改為取消、零次 stop，原位可正常轉寫替換。完整 372/372、退出 0，百詞 100/100、1,140 次操作。替身未連外；未涵蓋自動停頓送出或無法取得位置的同文移動。MAX1 唯讀 25.3。

雙端 38.8（379）建置與原簽章驗證通過，未部署。SHA-256：`build/OrbitTV-38.8.apk` 為 `0d2cad9d2ca6a1bb99f8f5929655dc5ac4a941adf95df6a2b56cd4c8a12eb78e`；`mobile-app/build/OrbitPhone-38.8.apk` 為 `c029d3c3a4a4bb6292d9c28276b65b9f309f3efd46a846ece1a755eb65da3f97`。

38.9（380）補修 157，不另計。`newlineReplacingSelectionAllowsTypingBeforeCallback` 多行欄拒絕換行後重試，替換「甲乙丙」的「乙」成功，游標回報前接著打 5 原漏字。`commitAtCursor` 僅在提交成功時清除舊選取狀態，現可得到「甲\n5丙」。五組 218/218、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 39.0（381）：176 / 1,000

176 `fixedKeyLabelsSurviveCandidateRefresh` 電視、手機各測注音、英文大小寫和符號，空候選改為兩個候選時，406 個固定鍵的字串參照變動 394 → 0，鍵名與矩形校驗值同為 1229534492。`Board` 預先拆好固定鍵列，仍依尺寸重算按鍵位置和動態內容。只證實鍵名字串重用，非整體配置量或實機耗時。完整 374/374、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3。

雙端 39.0（381）原簽章建置驗證通過，未部署。SHA-256：`build/OrbitTV-39.0.apk` 為 `c2445eb0f92aee29c9f850a1c9d20467f60273a11a5b92167d687fb3b3c315bf`；`mobile-app/build/OrbitPhone-39.0.apk` 為 `74b9daa1e80cc3cdf547b0cf49791b55f0ab5f25ca9259dc728a91289a1c815b`。

後續依指定將 SK1 從 37.6 原地升級至 39.0，裝置 APK 雜湊與上述電視版一致，首次安裝時間及預設輸入法不變。維持休眠，未實測輸入。

### 39.1（382）：177 / 1,000

177 `modifierOnReleaseCannotStrandDiagnosticRecording` 原 F5 啟動診斷後帶 Shift 放開，`TvRoutingTest.java:430` 仍未停止。`VoiceSetup` 讓原實體鍵的放開事件直接交給 `testKey` 核對裝置、時間和掃描碼。Shift＋F5 不誤啟動，另一裝置不能停，原裝置可停。五組 160/160，退出 0，百詞 100/100、1,140 次操作。模擬按鍵；MAX1 唯讀 25.3，39.1 未部署。

### 39.2（383）：178 / 1,000

178 `timedOutDiagnosticCannotRecalibrateRemote` 模擬錄音啟動逾時 10 秒後放開 F5，原第 467 行單次觸發設定遭覆寫。`VoiceSetup.testKey` 僅在測音還有效時校準；逾時保留原設定，重新按住三秒仍可改成放開送出。五組 161/161，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署或實測錄音。

### 39.3（384）：179 / 1,000

179 `ambiguousChoiceKeepsWorkingMicUntilDuplicateIsRemoved` 兩支 USB 麥克風無法分辨時，點「相同音源」原會將可用的內建音源改成錄音路由拒絕的 USB 組合。`RemoteSources.choose` 以同一份重複識別清單提示並阻止寫入；拔掉一支再開選單可正常選取。完整 377/377、退出 0，百詞 100/100、1,140 次操作。模擬音源，MAX1 唯讀 25.3，未部署。

### 39.4（385）：180 / 1,000

180 `liveAddressCollisionUsesSameLabelsForPickerAndRescan` 手機已連到新位址但尚未存入時，原選單兩筆同名電視都顯示「TV · 10.0.0.2」，掃碼只列舊清單中的一筆。`Home.displayHost` 讓名稱編號、選單、改名及重新掃碼共用即時位址，儲存重試仍核對舊位址。驗證兩筆分別編號、改名顯示新位址，掃碼提供兩個更新選項與另存，原配對資料不變。四組 100/100，退出 0，百詞 100/100、1,140 次操作。模擬位址，MAX1 唯讀 25.3。

雙端原簽章驗證通過，未部署。SHA-256：`build/OrbitTV-39.4.apk` 為 `c14f3ae41c5565d0038454bee3d0b1f7ee4d749ac6dc46842191a89e4c5525eb`；`mobile-app/build/OrbitPhone-39.4.apk` 為 `298c9707b74ee874e35df8e319829155cb6f9d3abe4623124c703ebdd4032aa8`。

### 39.5（386）：181 / 1,000

181 `heldSearchCannotSubmitLaterPhoneDraft` 按住搜尋後手機送「新」，原放開會送出「原新」而非「原」。`Board` 與 `OrbitIME` 將送出納入觸控退格的操作保護。按住回 BUSY，放開只送原草稿，取消後可接收；`hardwareDigitCancelsHeldSearch` 實體數字接手後不會被舊手勢送出，重新點按正常。完整 380/380、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，模擬 Play 搜尋，未部署。

### 39.6（387）：182 / 1,000

182 `shortPrefixReadRequiresFullWindowMatch` 編輯器只回傳游標前一字，輸入 you 原只剩 u。`OrbitIME.prefixMatches` 在短讀、非私人且尾段吻合時，用現有快照確認完整字首；退格回 yo、補全 YouTube，前文變 zzu 或缺少快照時拒絕替換。`privateShortPrefixCannotTriggerExtraction` 驗證私人欄位不額外擷取。五組 223/223、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，模擬短讀，未部署。

### 39.7（388）：183 / 1,000

183 `hiddenSelectionAtSameStartCannotBeReplacedByVoice` 編輯器未提供選取文字及回呼，快照從 2–2 改為 2–4 時，原語音回填把「保留原文」改成「保留新」。`OrbitIME` 在錄音開始、放開和回填前核對快照選取長度，拒絕矛盾的正反選取，回復單點後正常插入「保留新原文」。完整 381/381、退出 0，百詞 100/100、1,140 次操作。語音替身，MAX1 唯讀 25.3，未部署；無快照也無選取訊號時仍無法識別。

### 39.8（389）：184 / 1,000

184 `staleClippedWindowCannotCombineWithNewCursor` 舊快照在表情處截斷、即時游標已移至另一側，原以舊位置搭配新字元寬度回 EDITED，落在表情中間。`OrbitIME.cursorDelta` 比對兩次讀取重疊的字元，不符時拒絕移動；更新快照後左右鍵正常。五組 226/226、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。另驗半選表情原有安全拒絕及反向恢復，不計數。無重疊或重疊字元相同時無法藉此判斷快照是否過期。

### 39.9（390）：185 / 1,000

185 `confirmedDomainContinuesLikeTypedDomain` 用候選確認 `.com` 後再輸入句點，首選原補成 `site.com.com`。`OrbitIME.select` 成功後只保留末段供句點續接，沿用前文檢查；確認 `.com` 及 `@yahoo.com` 都可從首格接 `.tw`，外部改字後仍以 `.com` 為首選。完整 386/386，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

雙端原簽章驗證通過。SHA-256：`build/OrbitTV-39.9.apk` 為 `ce6301feab9c29f0476369a51ea7cc5f3f69174c9f7487fddf1fb3dd2aab0776`；`mobile-app/build/OrbitPhone-39.9.apk` 為 `7f0ae07440f0dbfee0a86b980c04a3c71632e945b37b7b62c3134b2eddc6e039`。

### 40.0（391）：186 / 1,000

186 `invertedTvInviteDecodesWithoutAcceptingBlankFrames` 反色配對碼原拋出 NotFoundException。`Scan.readQR` 一般與純碼解碼都失敗後才反轉既有二值矩陣重試。65 張正常、16 張反色合成影像讀回原配對內容，全黑與全白皆拒絕。四組 103/103、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署；未實測手機相機或量測無碼時的額外解碼成本。

### 40.1（392）：187 / 1,000

187 `oldSurfaceCannotStopOrReopenNewScanner` 已移除預覽的銷毀回呼原會把新掃描工作清空。`Scan.preview` 只允許仍在容器中的預覽開啟相機，銷毀僅停止自己建立的工作。舊回呼不干擾新掃描，新預覽正常關閉，延遲的舊尺寸通知不能重啟。四組 104/104、退出 0，百詞 100/100、1,140 次操作。相機替身，MAX1 唯讀 25.3，未部署。

### 40.2（393）：188 / 1,000

188 `PairScreen.render` 每批寫入 16 列。依 int 陣列元素數計算，1080p 的 756² 配對碼暫存 2,286,144 → 48,384 bytes，4K 的 1512² 暫存 9,144,576 → 96,768 bytes，不含點陣圖及物件額外開銷。`tvQrStripesPreserveEveryPixelAndInvite` 比對 2,857,680 個像素全部相符，兩張透過手機端讀回原邀請。完整 389/389、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署，未量實機峰值或速度。

雙端原簽章驗證通過。SHA-256：`build/OrbitTV-40.2.apk` 為 `7fc7cf17501646433a135c43f82da4e3c0f2d9795c1881ee162a62f157e31c66`；`mobile-app/build/OrbitPhone-40.2.apk` 為 `39f468ab8110ebf118282af1a3e76b6bc19aa6b4aa4b7b9725071149d75d37a9`。

### 40.3（394）：189 / 1,000

189 `unrelatedQrDoesNotEndPairingScan` 相機原將一般網址回傳首頁，結束配對掃描。`Scan` 現略過非 `Invite.SCHEME` 的結果，持續掃描。合成網址及 Wi-Fi 碼皆略過，版本不符仍交首頁嚴格解析並提示，有效邀請原樣傳回。四組 106/106、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，無實體相機或部署測試。

### 40.4（395）：190 / 1,000

190 `leavingVoiceButtonReleasesScrollBeforeFingerUp` 手機滑出語音按鈕後已取消錄音，父容器仍被禁止攔截。`Home.releaseVoiceTouch` 讓滑出、正常放開與錄音自行停止共用清理。滑出即解除限制，抬起未送出，下次按住正常結束一次。五組 146/146、退出 0，百詞 100/100、1,140 次操作。測試觀察父容器攔截狀態，未實機量測滑動；MAX1 唯讀 25.3，未部署。

### 40.5（396）：191 / 1,000

191 `repeatedSendCannotLeaveOldDestinationDialogOrEditBehindIt` 重複點傳送原會建立兩個目的地確認視窗，只追蹤第二個。`Home.send` 確認期間不再接受其他傳送或編輯事件。驗證單一視窗、退格不送出、取消後可立即重開、斷線關閉及草稿不變。完整 392/392、退出 0，百詞 100/100、1,140 次操作。合成點擊，MAX1 唯讀 25.3，未部署。

### 40.6（397）：192 / 1,000

192 `toolCallCannotCompletePartialPolish` 主候選輸出半句後改傳工具呼叫並結束，原未報錯。`VoiceApi.readPolish` 拒絕主候選的工具或函式呼叫，空工具清單、null 與其他候選不干擾純文字。`nonTextPolishKeepsEntireOriginal` 確認語音流程保留「測試」並提示，未以「測」取代。六組 191/191、退出 0，百詞 100/100、1,140 次操作。合成串流無連外，MAX1 唯讀 25.3，未部署。

### 40.7（398）：193 / 1,000

193 `diagnosticCannotCreditPreviousMicAfterRouteChange` 合成前一支有聲、後一支無聲，原誤報收音成功。`SpeechInput` 本機測音記住有效讀取間的音源變動，切回仍提示重測，下一次穩定來源可通過。完整 395/395、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未實錄。

雙端驗簽通過。SK1 原簽章相符，`pm install -r` 從 39.0 升級至 40.7；讀回 APK 與 `build/OrbitTV-40.7.apk` 完全一致，首次安裝時間及預設輸入法未變、服務連線正常。未操作前景或試打。`mobile-app/build/OrbitPhone-40.7.apk` 未部署。

### 40.8（399）：194 / 1,000

194 `stalledMicCannotUploadOnlyTheOpeningWords` 收到有效聲音後連續空讀，再放開原仍辨識一次；現在 `SpeechInput` 已開始收音後連續空讀達 1.5 秒即取消，辨識零次。短暫空讀後仍可送出，含靜音的 PCM 仍正常判定停頓。六組 193/193、退出 0，百詞 100/100、1,140 次操作。合成時鐘與錄音，未實測不同驅動的停頓；MAX1 唯讀 25.3，未部署。

### 40.9（400）：195 / 1,000

195 `cancellingUploadStopsBeforeNextAudioBlock` 模擬斷線尚未生效，在首塊寫完時取消，原仍寫完 96,000 位元組；現在 `VoiceApi` 與 `Pcm` 在請求及音訊分塊邊界檢查取消，只寫 32,768 位元組音訊且不寫結尾。正常傳輸及十分鐘分塊順序通過。六組 194/194、退出 0，百詞 100/100、1,140 次操作。記憶體串流，不能收回已交給傳輸層的資料；MAX1 唯讀 25.3，未部署。

### 41.0（401）：196 / 1,000

196 `deliveryWarningBelongsOnlyToTheOriginalTv` 改配其他電視後，新電視首次就緒原誤提示核對上一台的送達結果。`Home.finishJoin` 成功且識別碼改變才清除此警告；同台更新仍保留，兩者皆保留草稿與位置確認。四組 109/109、退出 0，百詞 100/100、1,140 次操作。模擬配對回覆，MAX1 唯讀 25.3，未部署。

### 41.1（402）：197 / 1,000

197 `damagedCachedHostCannotAddPickerRowsOrBlockRecovery` 含換行的位址原在清單項目內多顯示「假電視」。`PairStore.Pair` 忽略含控制字元、分隔字元及未配對代理字元的快取，`Home` 顯示「位址待確認」。讀取不改寫，`tv.local` 保留；模擬就緒後更新位址且保留授權。四組 110/110、退出 0，含本機區網探索，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 41.2（403）：198 / 1,000

198 `scrollingAcrossOriginalButtonCannotSkipPolish` 手機潤稿時原一碰按鈕便選原文。`Home` 改為按鈕內放開才確認；滑出、取消、多指與潤稿先完成都不誤觸，正常點擊及無障礙點擊仍能選原文。六組 197/197、退出 0，百詞 100/100、1,140 次操作。模擬觸控，MAX1 唯讀 25.3，未部署。

### 41.3（404）：199 / 1,000

199 `nonEdgeEventCannotEndOrCalibrateDiagnostic`、`nonEdgeCannotStopSystemMic` 診斷原把非按下事件一律當成放開；合成 ACTION_MULTIPLE 使 F5 改寫單次觸發校準，確認鍵中途停止收音。`VoiceSetup` 兩個按鍵入口只接受按下和放開。兩例原皆失敗，現在真正放開仍可結束及校準。六組 199/199、退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未實機重現、未部署。

### 41.4（405）：200 / 1,000

200 `disappearingCameraDoesNotHideWorkingScanner` 相機清單列舉後某鏡頭消失，原整個掃描頁結束。`Scan.start` 逐一處理無法取得鏡頭資料的錯誤。失效鏡頭排在可用鏡頭之前或之後都能建立預覽，全部失效仍回傳錯誤。合成 Camera2，未涵蓋選定後才拔除。

### 第四階段報告：151–200

36.2（353）→ 41.4（405），完成 200/1,000（20%），尚餘 800。按主因各計一次：

- 語音與診斷 20：151–152、164–167、172–173、175、177–179、183、190、192–195、198–199。
- 鍵盤、輸入及設定 13：157–159、161–163、170–171、174、181–182、184–185。
- 配對、掃碼與連線 14：153–156、168–169、180、186–187、189、191、196–197、200。
- 效能 3：160、176、188。媒體查詞配置中位數減少 10.70%；候選更新時固定鍵字串參照變更 394 → 0；4K 配對碼暫存陣列 9,144,576 → 96,768 B，非整機記憶體或速度。

`testDebugUnitTest` 退出 0，338 → 403 全數通過，0 跳過。起點 25.5 為 128 項。百詞 100/100，780 移動加 360 確認仍為 1,140 次。雙端建置退出 0，`aapt` 核對版本及套件、`apksigner` 驗證與 SK1 原簽章相符。SHA-256：

- `build/OrbitTV-41.4.apk`：`0b71e0313e3efd173c277b196d3462419b26a3fb7e0a4b8be828a05a8b50ba7a`
- `mobile-app/build/OrbitPhone-41.4.apk`：`d4064765efc0a3c533737c9d1ffa04fa1985fef2fab3494fa8bfd94192a8269b`

SK1 本階段已從 39.0 更新至 40.7，讀回 APK 一致、預設輸入法及首次安裝時間不變。MAX1 唯讀 25.3。41.4 未部署；尚未實測真人錄音、模型服務、實體多鏡頭切換及電視遙控器試打。

### 41.5（406）：201 / 1,000

201 `autoPauseChecksEditorBeforeSendingRecording` 停頓後編輯器靜默改變選取，原仍辨識一次；辨識後才改變則仍潤稿一次。`OrbitIME` 將當次目標檢查交給 `SpeechInput`，在主執行緒排入兩段工作前各核對一次。辨識／潤稿呼叫次數分別為 0/0、1/0，原位則為 1/1 且成功回填。首輪完整 404/404，補驗潤稿後七組 243/243、退出 0，百詞 100/100、1,140 次操作。合成 SK1 路由、未連外；無法撤回檢查後已送出資料。MAX1 唯讀 25.3，未部署。

### 41.6（407）：202 / 1,000

202 `staleSnapshotCannotAuthorizeReselectDeletion` 舊快照仍為「五百」，即時已為「其他」，原重選會刪空。`OrbitIME.reselect` 檢查即時前文及選取範圍，有矛盾便保留原文、學習次數並撤銷重選。`privateReselectionUsesOnlyExistingSnapshotChecks` 確認禁止個人化欄位不新增前文讀取，僅沿用快照；無即時資料時仍可能無法辨認舊快照。四組 193/193，退出 0，百詞 100/100、1,140 次操作。合成編輯器，MAX1 唯讀 25.3，未部署。

### 41.7（408）：203 / 1,000

203 `staleFollowCannotOverwriteSelectionOrAppendToDifferentWord` 選完「周杰倫」後，選取其他文字仍可送出「演唱會」。`OrbitIME.select` 在提交聯想詞前檢查已提交前文與選取，矛盾時撤銷舊候選與重選。保留選取的「保留」及已替換的「其他人」，重新組字「五百」仍可替換。正常連續聯想與重選通過。四組 194/194，退出 0，百詞 100/100、1,140 次操作。依賴編輯器提供即時資訊；MAX1 唯讀 25.3，未部署。

### 41.8（409）：204 / 1,000

204 `staleFullWindowCannotMoveIntoReplacementEmoji` 完整舊視窗仍為「甲丙丁乙」，即時已變「甲🌺乙」，原向右一步會回 EDITED 並切入代理對。`cursorDelta` 非私人欄位移動時多核對一個相鄰字元，有矛盾就拒絕；左右均保留位置，視窗更新後能跨整個表情。不同於 184 的跨視窗半字拼接。四組 195/195，退出 0，百詞 100/100、1,140 次操作。即時讀取不可用或相鄰單元相同仍可能無法判定；未量實機讀取成本。MAX1 唯讀 25.3，未部署。

### 41.9（410）：205 / 1,000

205 `originalReleaseAfterPolishCannotStartAnotherRecording` 鍵盤按住「用原文」期間潤稿先完成，原放開後啟動第二次錄音。`Board` 記住當次用途，結束後放開不啟動錄音，下一次按下仍正常；不同於 198 的手機控制頁。完整 409/409，退出 0，百詞 100/100、1,140 次操作。合成觸控，MAX1 唯讀 25.3，未部署。

雙端建置、原簽章及套件版本核對通過。SHA-256：`build/OrbitTV-41.9.apk` 為 `e44e645cf4f0394fb40577d2467c0a646b89bf65cbdaa5b72d96cd8e58f9a5ed`；`mobile-app/build/OrbitPhone-41.9.apk` 為 `bb5cd1e45c4b28c7fd743e7373e1cd3e9713417b6e53c2dd404c5fab5461b497`。

SK1 由 40.7 覆蓋升級至 41.9，安裝後 APK 雜湊一致，初次安裝時間不變，預設與目前輸入法皆為 Orbit。實機維持休眠，未試打。

### 42.0（411）：206 / 1,000

206 `accessibleVoiceActionTracksPhaseNotVolume` 錄音時畫布已更新，無障礙按鈕仍找不到「結束錄音」。`Board.voiceChanged` 在語音階段改變時更新操作名稱，音量更新沿用同一按鈕，舊按鈕不能停止錄音，潤稿時可選原文。篩選 95/95，退出 0，百詞 100/100、1,140 次操作。模擬無障礙點擊，未實測 TalkBack。MAX1 唯讀 25.3。

### 42.1（412）：207 / 1,000

207 `newTouchCannotDiscardOngoingRemoteRecording` 遙控器先錄音，再觸摸語音鍵滑出，原本會取消既有錄音。`Board.VoiceTouch` 區分開始、停止與用原文，只有本次手勢啟動的錄音才因滑出取消。遙控器放開可回填，主動點擊仍可停止。四組 131/131，退出 0，百詞 100/100、1,140 次操作。模擬錄音，MAX1 唯讀 25.3。

### 42.2（413）：208 / 1,000

208 `heldExpandCannotUndoNewAccessibleChoice` 按住「選字」之後無障礙選取「一」，原放開誤觸同位置的「重選」，草稿變空。將選字與重選納入候選改變的手勢取消範圍。現在保留「一」，再次點擊仍可重選並提交。四組 196/196，退出 0，百詞 100/100、1,140 次操作。模擬 Play 草稿，MAX1 唯讀 25.3。

### 42.3（414）：209 / 1,000

209 `restartCannotTurnHeldNextIntoSend`、`heldConfirmCannotSubmitChangedCustomAction` 同一欄位重啟，原觸控及遙控器放開會執行新動作 4、124。`onStartInputView` 比對動作旗標、編號及標籤，取消過期送出與無障礙目標，保留注音和草稿；新操作正常，`sameCaptionCannotReuseChangedAccessibleAction` 亦通過。五組 234/234，退出 0，百詞 100/100、1,140 次操作。模擬編輯器，MAX1 唯讀 25.3。

### 42.4（415）：210 / 1,000

210 `incompleteContextChecksAvailableWindow` 改「周杰倫」為「王大倫」，前文只回「倫」時原本仍送出「演唱會」。`matchesCommittedWord` 在非私人欄位資訊不足時與英文補全共用快照核對。短讀、無前文均拒絕矛盾快照，正常連續聯想及無快照相容行為保留；若兩者均無資訊，仍無法察覺替換。`testDebugUnitTest` 全 11 組 416/416，退出 0，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3，未部署。

雙端建置、原簽章及套件版本核對通過。SHA-256：`build/OrbitTV-42.4.apk` 為 `d2db88d08e67079a3800bfaff28aef5a1561c2abbe5983d41573d73bd5140a2f`；`mobile-app/build/OrbitPhone-42.4.apk` 為 `4ac7daae9f55ed285a6d8e7514f14c33b09c7066187f58aabfa8c33f323bfd94`。

### 42.5（416）：211 / 1,000

211 `hotPlugWhileChoosingCannotReplaceWorkingSource` 開啟選單後才插入第二支相同 USB 麥克風，原會覆寫可用的內建音源。`RemoteSources.choose` 在儲存時重查，拒絕重複或已離線的一般裝置，保留按鍵期間暫現音源。重新接入單一 USB 可選。四組 122/122，退出 0，百詞 100/100、1,140 次操作。模擬熱插拔，MAX1 唯讀 25.3。

### 42.6（417）：212 / 1,000

212 `sk1BridgeCannotFollowReusedPort` 合成測試補足橋接首幀後，確認錄音中同編號改地址仍會回填。`SpeechInput.record` 保存連接時地址，逐次核對類型及地址。地址或類型不同時辨識零次，同路由換物件仍可辨識一次。五組 147/147，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未在 SK1 實測同編號重用，未連外。

### 42.7（418）：213 / 1,000

213 `qrCameraUsesSharedResolutionInEitherOrientation` 長邊同為 1280 時原依列舉順序選 1280×960。`Scan.commonSize` 以短邊距離 720 作第二順位，雙方向、倒序、窄幅與唯一尺寸通過。此例每幀亮度複製 1,228,800 → 921,600 位元組（減少 25%），非實機速度量測。四組 113/113，退出 0，百詞 100/100、1,140 次操作。合成影像，MAX1 唯讀 25.3。

### 42.8（419）：214 / 1,000

214 `overlappingRenamePreservesNewerAlias` 兩個改名視窗先後儲存，舊表單原把「書房」蓋成「客廳」。`Home.rename` 比對開啟時與最新的原名、別名，衝突保留輸入並提示；重新開啟可改為「樓上」，中途更新的連線位址保留。五組 117/117，退出 0，百詞 100/100、1,140 次操作。合成配對、同程序主執行緒，MAX1 唯讀 25.3。

### 42.9（420）：215 / 1,000

215 `oldRemovalCannotEraseSameIdReplacement` 重新配對沿用 ID 後，舊解除確認原會清空新配對。`Home.confirmRemoval` 對照原名稱、別名與封存配對資料，保護一般及失效記錄的移除；新資料、使用中 ID 與草稿保留，正常解除通過。合成配對。`testDebugUnitTest` 全 11 組 420/420，退出 0，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3，未部署。

雙端建置、原簽章及套件版本核對通過。SHA-256：`build/OrbitTV-42.9.apk` 為 `76ec5728f309959de14f5ebee1f8532d1735f8a0ccaf8b21aca7fd395b6e71e2`；`mobile-app/build/OrbitPhone-42.9.apk` 為 `32c9e176a519b7404b7959406677aa45ea79a7c960667826b5973074841ed682`。

### 43.0（421）：216 / 1,000

216 `unavailableNetworkMonitorDoesNotPreventPauseOrResume` 模擬解除網路監聽拋出 `IllegalArgumentException`，原在 `Home.closeLink` 中斷暫停。現在即使系統拒絕註冊仍由 Link 重試，解除失敗仍清除連線與輸入目標。三次恢復皆啟動連線，只解除兩次已註冊的監聽。四組 116/116，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未改實機網路設定。

### 43.1（422）：217 / 1,000

217 `delayedScanCannotReplaceNewerPairing` 掃碼交換等待期間同 ID 已換授權，舊回覆原仍呼叫儲存一次。`Home.finishJoin` 儲存前檢查原授權，衝突時零次儲存、提示重新掃描並保留草稿；重新選定後僅別名與位址改變仍可儲存一次。五組 120/120，退出 0，百詞 100/100、1,140 次操作。合成回覆與儲存替身，未更動真實配對。MAX1 唯讀 25.3。

### 43.2（423）：218 / 1,000

218 `cancelledStopGesturePreservesAccessibleRecording` 手機先點擊啟動錄音，再按語音鍵滑出，原有錄音被取消。`Home` 區分按住錄音、停止、使用原文。取消停止手勢、滑出、多指均保留原錄音，明確點按停止一次，按住新錄音滑出仍取消。六組 203/203，退出 0，百詞 100/100、1,140 次操作。合成手勢與錄音替身，未實測 TalkBack。MAX1 唯讀 25.3。

### 43.3（424）：219 / 1,000

219 `scannerRequiresOrientationBeforePreferringBackCamera` 後鏡頭缺少方向資料時，原本會取代可用前鏡頭並結束掃描。`Scan.start` 先排除缺少方向的鏡頭。兩種列舉順序都能使用前鏡頭備援；資訊完整仍優先開啟後鏡頭，僅有缺失鏡頭時回報錯誤。四組 119/119，退出 0，百詞 100/100、1,140 次操作。模擬 Camera2，未實測多鏡頭手機。MAX1 唯讀 25.3。

### 43.4（425）：220 / 1,000

220 `typingDoesNotRewriteUnchangedButtonLabels` 手機在「原稿」後連續輸入 100 個「字」，五個按鈕的文字異動由 500 次降至 0 次。`Home.refresh` 共用當次電視名稱，文字不同才設定；計數為 306 位元組，進入錄音時按鈕文字更新一次、傳送停用。這是模擬操作次數，非耗時量測。`testDebugUnitTest` 11 組 425/425、退出 0（1 分 58 秒），百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3，未部署。

雙端建置、版本及原簽章核對通過。SHA-256：`build/OrbitTV-43.4.apk` 為 `964e452f162cc6c10782676ce5cf161cf8f3121b133ff98c2764fb28fb524ecc`；`mobile-app/build/OrbitPhone-43.4.apk` 為 `7cde79538a8032ff0d1b3771a6868d0aeb9d149c7f8523b14e8bd5962f8b8427`。

### 43.5（426）：221 / 1,000

221 `staleSelectionCannotCollapseInsideReplacementEmoji` 實際選取「🌺」時，過期視窗原允許左右鍵將游標移至字元中間。`OrbitIME.moveCursor` 在非私人欄折疊選取前核對可取得的即時選取內容。長度不同、等長異文皆保留正反選；視窗恢復後兩方向可移動。四組 201/201，退出 0，百詞 100/100、1,140 次操作。模擬編輯器，未提供即時內容或同文異位時仍無法辨認所有過期視窗。MAX1 唯讀 25.3。

### 43.6（427）：222 / 1,000

222 `playDraftHintNamesActualAction` 自訂動作「查詢」原仍提示選「搜尋」。`Board.draftPreview` 改用按鍵的實際動作名稱。預設搜尋、自訂查詢、草稿「123│」、送出動作 123 及清空後提示均通過。四組 202/202，退出 0，百詞 100/100、1,140 次操作。模擬 Play 欄位，未在商店實測。MAX1 唯讀 25.3。

### 43.7（428）：223 / 1,000

223 `accessibleToneAndCursorNamesOperateOriginalKeys` 原無障礙節點僅有符號，找不到「游標左移」。`Board.onLayout` 補上左右游標與二聲、三聲、四聲、輕聲名稱。模擬點擊游標 1→0→1、按三聲輸入「ㄇㄚˇ」。四組 203/203，退出 0，百詞 100/100、1,140 次操作。未實測 TalkBack 發音。MAX1 唯讀 25.3。

### 43.8（429）：224 / 1,000

224 `inactivePageKeyPreservesSinglePageConfirmation` 只有一頁時按確認再按翻頁鍵，原本漏送「甲」。`Board.canPage` 區分候選列與展開格，`OrbitIME` 消耗無效翻頁鍵但保留確認。兩種布局的上下頁與頻道鍵均通過，真正翻頁仍取消舊確認。四組 204/204，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3。

本輪依使用者要求在第 250 項驗證與階段報告後暫停，不啟動第 251 項。

### 43.9（430）：225 / 1,000

225 `candidateNamedLikeFunctionDoesNotInvokeIt` 選取「語音」原送出空字串。`Board`、`OrbitIME` 依列與欄位辨認功能鍵和翻頁鍵，不以候選文字觸發。合成七種同名候選驗證繪製、短按送字及長按展開，非實機錄音。完整 11 組 430/430，退出 0，1 分 59 秒，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3。雙端原簽章驗證通過，`build/OrbitTV-43.9.apk` SHA-256 `b2d030c2e1556e288806603dddbbf4b76fa52456438a4df64b8aa1ffde1238ad`，`mobile-app/build/OrbitPhone-43.9.apk` SHA-256 `6322b1343eead2ef013a49ef9a449ccc6b536316f8027da89afe3d60cb02f602`。

### 44.0（431）：226 / 1,000

226 `digitLayoutChangePreservesCurrentAndRememberedFocus` 手機四排數字切換單排後原把「ㄉ」變成「ㄌ」。`Board.detectLayout` 依字母列偏移與數字順序換算目前、候選返回及中英文記憶位置，取消舊觸控。模擬直橫切換及精簡設定，驗證「ㄉ」、數字 0、候選「甲」與返回。五組 249/249，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未實機旋轉。

### 44.1（432）：227 / 1,000

227 `unpairDialogBlocksDelayedTvCommands` 解除確認中延遲退格原進入傳送。手機 `Home` 讓解除與傳送確認互斥，保留草稿，取消後恢復。首輪 121/122，`twoDestinationsAndCancelUnpair` 發現取消傳送後無法立即解除；取消鍵改為立即關閉該視窗後四組 122/122，退出 0，百詞 100/100、1,140 次操作。離線連線替身，未真正退格或解除配對。MAX1 唯讀 25.3。

### 44.2（433）：228 / 1,000

228 `stalePickerCannotActOnReplacementWithSameId` 舊選單原會開啟替換配對的移除視窗。`Home.currentChoice` 在選擇、改名與掃碼替換前比對原授權及名稱，保留草稿與單純位址變更。`staleReplacementMenuCannotStartExchange` 驗證改名後不啟動交換。合成資料與離線替身，四組 124/124，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3。

### 44.3（434）：229 / 1,000

229 `oldConnectionCannotRewriteReplacementHost` 舊連線就緒回覆原把同編號新配對的位址 10.0.0.3 改寫為 10.0.0.1。`Home` 保留連線的配對快照，`PairStore` 寫入探索位址前核對原授權。正常改名可更新，重載清單並暫停再恢復後新配對資料仍完整不變。離線替身；四組 125/125，退出 0，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3。

### 44.4（435）：230 / 1,000

230 `phoneVoiceClickNamesFollowAvailableAction` 手機語音按鈕原無點擊說明，只提供按住與放開提示。`Home.refresh` 保留觸控文字，提供開始錄音、結束並轉寫及使用原文的讀屏名稱，處理中停用，潤稿時恢復。語音替身各動作一次，未真人 TalkBack 或錄音。完整 11 組 436/436，退出 0，2 分鐘，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3。雙端原簽章通過，`build/OrbitTV-44.4.apk` SHA-256 `46af9ee4231ad3119fdcabf900f21a80c0a8875b323080e571010a3c0c232fe9`，`mobile-app/build/OrbitPhone-44.4.apk` SHA-256 `3ff2910da6648cce8d297872ba0a35e07e43aa06f4cf5ad555944a10b81087bb`。

### 44.5（436）：231 / 1,000

231 `missingInitialSamplesCannotUploadOnlyTheTail` 音源就緒後五秒仍無首次取樣，驅動後來才回傳尾音，原仍辨識一次。`SpeechInput.record` 在首筆取樣前持續空讀達五秒即取消，辨識零次；200 毫秒後正常取樣仍辨識一次。有資料的安靜音訊不算空讀。四組 124/124，退出 0，百詞 100/100、1,140 次操作。虛擬時鐘與語音替身，未測實際驅動。MAX1 唯讀 25.3。

### 44.6（437）：232 / 1,000

232 `cancelledQueueSkipsVoiceProfileLoad` 十筆手動取消與一筆啟動逾時的工作，排到時原仍讀取語音設定 11 次。`SpeechInput.Session.run` 在載入前也檢查取消，失效工作零次載入、零取樣，下一筆正常工作讀取與辨識各一次。測試直接處理 11 筆而非使用最多五筆的助手。五組 128/128，退出 0，百詞 100/100、1,140 次操作。設定與錄音替身，未存取真實憑證。MAX1 唯讀 25.3。

### 44.7（438）：233 / 1,000

233 `gridFocusOnlyRelayoutsAcrossPageBoundary` 展開格同頁左右移動 100 次，布局請求從 100 降為 0。`Board.gridMove` 同頁只重繪，跨頁仍重排，舊節點不能送字，新末頁候選可點選。四組 207/207，退出 0，58 秒，百詞 100/100、1,140 次操作。Robolectric 計數，非實機幀率。MAX1 唯讀 25.3。

### 44.8（439）：234 / 1,000

234 `staleCompletionCannotReplaceNewerPrefix` 輸入 you 再加 t，舊 YouTube 讀屏按鈕原將 yout 補成 youtube。`Board.target` 依候選陣列更換同名候選節點，舊點擊保留 yout，單純重排重用新節點，點擊後正常補成 youtube。四組 208/208，退出 0，58 秒，百詞 100/100、1,140 次操作。模擬點擊，未測真人 TalkBack。MAX1 唯讀 25.3。

### 44.9（440）：235 / 1,000

235 `staleCaretCannotSkipLiveSelection` 手機移動游標時，快照仍為單點而實際已選取「🌺」，原回 EDITED。`OrbitIME.cursorDelta` 在非私人欄位拒絕與單點快照矛盾的即時選取，保留正反選，快照更新後左右鍵正常折疊至相應邊界。模擬編輯器，無即時選取資訊時仍無法判斷。完整 11 組 441/441，退出 0，1 分 59 秒，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3。雙端原簽章通過，`build/OrbitTV-44.9.apk` SHA-256 `27374a18fcaf307684a752f96fe2e6b66968fb3215a32049dc783582b1f9e7e6`，`mobile-app/build/OrbitPhone-44.9.apk` SHA-256 `94adc49613e47a057ba77d6a7553e63cbab85a27b5e618718407e17cd1e43775`。

### 45.0（441）：236 / 1,000

236 `sameFieldReconnectKeepsWarningAfterScanError` 重連相同電視欄位原只顯示「無法使用相機」，遮住未確認送達的警告。`Home.pairingError` 立即合併提示，不依賴切換欄位，警告只出現一次，草稿保留。四組 128/128，退出 0，64 秒，百詞 100/100、1,140 次操作。模擬掃碼失敗與重連，MAX1 唯讀 25.3。

### 45.1（442）：237 / 1,000

237 `replacementBlocksOldTransmission` 改名後左移正常，接著更換同編號授權，原仍傳送排隊的退格。`Home.transmit` 每次交給連線前核對現存配對與連線授權，衝突時斷線並保留草稿，兩次傳送降為一次，後續文字亦未送。首輪 125/129，四個離線測試只注入連線而缺配對快照，補齊合成資料保留斷言，重跑 129/129，退出 0，60 秒，百詞 100/100、1,140 次操作。未測網路中已發出的指令，MAX1 唯讀 25.3。

### 45.2（443）：238 / 1,000

238 `missingCameraFramesTimeoutOnlyCurrentCapture` 原相機無回覆十秒仍停在預覽，只設有 60 秒掃碼總時限。`Scan.Capture` 加入首幀十秒檢查，舊預覽銷毀後不干擾新工作，已有首幀不會誤停，缺幀則提示重新開啟相機。虛擬時鐘與模擬首幀狀態，未測真實鏡頭。四組 130/130，退出 0，63 秒，百詞 100/100、1,140 次操作，MAX1 唯讀 25.3。

### 45.3（444）：239 / 1,000

239 `qrPlaneCopiesOnlyVisibleBytesFromOffset` `Scan.readQR` 無列填充時整幀複製，1280×720 的 ByteBuffer.get 呼叫依程式路徑由 720 降為 1，資料量不變。偏移 17、尾端 13、列距 1280 與 1312 各 921,600 位元組逐一核對，解碼與終點相同。原版對照通過，修後四組 131/131，退出 0，62 秒，百詞 100/100、1,140 次操作。非實機速度量測，MAX1 唯讀 25.3。

### 45.4（445）：240 / 1,000

240 `stalledStopDoesNotKeepSessionOrUploadLateAudio` 放開三秒後原仍占用錄音狀態。`SpeechInput` 手動停止或自動停頓改設三秒收尾期限，延遲啟動通知不再覆寫，逾時零辨識，下一次正常辨識四秒後仍有效、完成一次。虛擬時鐘與錄音替身，不能強制終止阻塞的硬體驅動。全 11 組 446/446，退出 0，1 分 55 秒，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3。雙端原簽章通過，`build/OrbitTV-45.4.apk` SHA-256 `26c84b78dc29dfc795d0a8e297ef0093f1864bbce88f09852874ac95528f04c6`，`mobile-app/build/OrbitPhone-45.4.apk` SHA-256 `64d41a2ce17c7e4dacb0cc363b77d1273cf359f785624576d25caaa96697ddb8`。

### 45.5（446）：241 / 1,000

241 `nonAssistantDeltaCannotJoinPolishedText`、`mixedRolePolishPreservesOriginal` 主候選混入工具訊息，原將「測試」換成「半句工具結果」。`VoiceApi.readPolish` 拒絕明示非助理角色，回填完整原文一次並提示；助理、未指定角色及備選隔離通過。離線串流，五組 152/152，退出 0，59 秒，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3。

### 45.6（447）：242 / 1,000

242 `queuedPolishRespectsLaterOptOut` 排隊期間改為快速辨識，原仍呼叫一次潤稿。`SpeechInput.beginPolish` 執行網路工作前重讀偏好，快速辨識與搜尋欄自動模式都不再送出原文，兩次均回填「測試」；一般欄自動模式仍正常潤稿一次。離線替身，無法撤回已發出的請求。五組 153/153，退出 0，60 秒，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3。

### 45.7（448）：243 / 1,000

243 `voiceCannotInsertIntoChangedTextAtSameOffset` 編輯器同位置換文後舊語音原將「丙乙」改成「丙新乙」。`OrbitIME.beginVoice` 在非 Play 語音欄位核對可用的左右相鄰碼點。左側換字不回填、右側換字放開不轉寫，重新錄音正常插入「丙新丁」。無法辨識相鄰文字不變的遠端修改。六組 258/258，退出 0，74 秒，百詞 100/100、1,140 次操作。替身測試，MAX1 唯讀 25.3。

### 45.8（449）：244 / 1,000

244 `unreportedHiddenSelectionCannotDeletePrecedingText` 編輯器反選花朵、不回傳選取文字且尚無回呼時，退格原回報 EDITED。`OrbitIME.eraseText` 對非私人欄位核對快照，選取範圍與單點狀態衝突時保留「甲🌺乙」。收到回呼後可刪除花朵，再退格留下「乙」。快照也缺失時仍無法識別。四組 211/211，退出 0，59 秒，百詞 100/100、1,140 次操作。MAX1 唯讀 25.3，未部署。

### 45.9（450）：245 / 1,000

245 `missingLivePrefixStillChecksHostSnapshot` 即時前文不可用且網址已改時，原補成 `new-site.tw`。`OrbitIME.matchesTypedPrefix` 以可用快照核對，現補 `new-site.com`，正常續接 `.tw`。字首 you 被換為 abc 後續打 n，只保留 n。完全無資料時維持相容行為。全 11 組 452/452，退出 0，2 分鐘，百詞 100/100、780 移動、360 確認。MAX1 唯讀 25.3。雙端原簽章驗證成功，`build/OrbitTV-45.9.apk` SHA-256 `27324cdc360eb5eb17bffcda59651dfca17297e0df5e60a47892dd9b5c74d6b8`，`mobile-app/build/OrbitPhone-45.9.apk` SHA-256 `45172018a8a9b72b450ee1049cbb9373c0827399ad0ae862aea8e2dd6470fd4a`。

### 46.0（451）：246 / 1,000

246 `phoneCannotInterleaveWithHeldDigits` 數字鍵連發間原接受手機文字。`OrbitIME` 在刷新前登記按住狀態，期間回 BUSY，放開通知手機恢復；0 和 9 連發後依序得到「00新99新」。四組 213/213，退出 0，59 秒，百詞 100/100、1,140 次操作。模擬實體按鍵及手機請求，MAX1 唯讀 25.3。

### 46.1（452）：247 / 1,000

247 `volumeAdjustmentDoesNotDiscardSpeech` 原調高音量會取消錄音。`OrbitIME.onKeyDown` 保留語音鍵優先判斷，一般音量增減與喇叭靜音交給系統，三鍵後可正常回填「保留」，返回仍取消。四組 130/130，退出 0，58 秒，百詞 100/100、1,140 次操作。合成按鍵，未實測音量，MAX1 唯讀 25.3。

### 46.2（453）：248 / 1,000

248 `heldCursorCannotRetargetIncomingDraft` 初測手機直向無游標鍵，改用電視橫向後重現移動未完成即寫入「甲乙新」。`Board.onTouchEvent` 將左右鍵納入編輯手勢，按住時回 BUSY，放開後游標 2→1→2，手機恢復傳送。篩選四組 160/160，退出 0，51 秒，百詞 100/100、1,140 次操作。模擬觸控，MAX1 唯讀 25.3。

### 46.3（454）：249 / 1,000

249 `staleSearchCannotSubmitLaterDraft` 原草稿「甲」的舊搜尋節點會送出後來的「甲乙」。`Board.onLayout` 在 Play 草稿更換時換掉搜尋節點，舊點擊不送出，單純重排沿用新按鈕，新點擊正常提交。三組 108/108，退出 0，45 秒，百詞 100/100、1,140 次操作。模擬無障礙點擊，MAX1 唯讀 25.3。

### 46.4（455）：250 / 1,000

250 `pendingBackCannotEraseLaterSelection` 按住返回後才反向選取「保留」，原將「保留原文」刪成「原文」。`OrbitIME.onUpdateSelection` 在非 Play 欄位選取改變時取消待執行的返回操作並通知手機。舊長按保留原文與選取範圍，重新長按可正常刪除。全 11 組 457/457，退出 0，2 分 2 秒，百詞 100/100、1,140 次操作。合成回呼；若編輯器未通知仍無法以此辨識。MAX1 唯讀 25.3。

## 第 201–250 項階段報告：依指示在 250 / 1,000 暫停

本階段 50 項各計一次，雙端由 41.4（405）升至 46.4（455）。剩餘 750 項未執行；如獲指示續接，從 251 開始，先重現獨立問題，不重計本階段工作。

- 鍵盤、選字與無障礙 18 項：202–204、208–210、221–226、234–235、244–245、249–250。防止舊選取、舊按鈕及待執行的刪除破壞新文字。
- 語音與隱私 15 項：201、205–207、211–212、218、230–232、240–243、247。排隊期間停用潤稿時額外呼叫 1→0；串流角色不符回填原文。
- 配對、掃碼與手機控制 13 項：214–217、219、227–229、236–238、246、248。阻止舊授權覆寫或傳送，避免數字連發及游標手勢期間混入手機文字。
- 效能 4 項：213、220、233、239。特定掃碼尺寸每幀亮度資料少 25%；連續輸入 100 字的按鈕文字更新 500→0；選字格同頁移動 100 次重排 100→0；無填充 720p 亮度讀取呼叫 720→1。以上是合成資料與操作計數，不是實機速度。

`testDebugUnitTest` 退出 0，上一階段 403/403，本次 457/457，0 失敗、0 錯誤、0 略過。百詞維持 100/100，780 移動、360 確認。建置退出 0，`aapt` 核對套件版本，`apksigner` 驗證原簽章。SHA-256：

- `build/OrbitTV-46.4.apk`：`374f7c4ebaca175a85ddfcbcd5627a8012b863733ca48c868d2193ae67d3d8f0`
- `mobile-app/build/OrbitPhone-46.4.apk`：`45f96131bda023cb8235c6e583dea16f49032e136e5d3f77c88182e6d280a07b`

UGOOS SK1（Android 14）由 41.9（410）覆蓋更新，`pm install -r -S 2426086` 退出 0、Success。讀回 46.4（455），base.apk SHA-256 與電視 APK 一致，首次安裝時間 2026-12-20 02:45:34 和預設 Orbit 輸入法不變。裝置維持休眠，`mCurMethod=null`、`mInputShown=false`，未確認喚醒後綁定、試打、真人語音與 TalkBack。MAX1 唯讀 25.3，未更新；手機版未部署。

## 第 251–350 項：基準 main a7898e3，46.4（455）

基準 457/457，百詞 100/100、780 移動、360 確認。前階段後續已在 SK1 確認 46.4 鍵盤綁定、試打 w1 並清空。本階段不部署。

### 46.5（456）：251 / 1,000

251 `mixedReplyIdsCannotSplicePolishedText`、`mixedReplyIdsPreserveOriginal` 原將回覆 A「請」和 B「刪除」拼成「請刪除」取代「測試」。`VoiceApi.readPolish` 對主候選核對明示的回覆 ID，矛盾時只回填原文並提示；相同編號、中間缺省及獨立備選通過。未提供 ID 時無法辨識混流。離線五組 157/157、退出 0，63 秒，百詞 100/100、1,140 次操作。PowerShell 改用完整路徑後 MAX1 唯讀核實 25.3。

### 46.6（457）：252 / 1,000

252 `embeddedControlsCannotReachEditorFromEitherModel` 轉寫正文中的退格控制碼原未被拒絕。`VoiceApi.checkedText` 共用檢查拒絕內嵌退格、ESC、DEL、CSI，保留 Tab、換行、表情及原本的 NUL 清理。離線五組 158/158、退出 0，62 秒，百詞 100/100、780 移動、360 確認。MAX1 唯讀核實 25.3，未部署。

依指示本回合停止於 252。第 253 項 `cancelledResponseStopsBeforeNextRead` 僅加入本機前測，取消後再次讀取未拋出 InterruptedIOException（VoiceApiTest.java:64，退出 1，20 秒）。已重現，未修正、不計數。
