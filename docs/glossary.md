# Glossary

One term per concept, in all three app languages (AGENTS.md §8.1, §12).

> ⚠️ All `de` and `nds` entries are agent drafts. They need native-speaker
> review. The `nds` entries follow the proposed spelling in ADR-0009.

| Concept (code name) | English | Deutsch | Plattdeutsch | Notes |
|---|---|---|---|---|
| App name | Tohoop | Tohoop | Tohoop | Never translate |
| `List` | list | Liste | List | |
| Sub-list | sub-list | Unterliste | Ünnerlist | |
| Sub-task (`parentId` on a task) | sub-task | Unteraufgabe | Ünneropgaav | One level, ADR-0022 |
| Move to | move to | verschieben nach | verschuven na | Move sheet for lists and tasks |
| Attachment | attachment | Anhang | Anhang | Photo, picture or file on a task, ADR-0029 |
| Flat view | flat view | flache Ansicht | flache Ansicht | nds: review |
| `Task` | task | Aufgabe | Opgaav | |
| Shopping list (`kind=shopping`) | shopping list | Einkaufsliste | Inkoopslist | |
| Household (`kind=household`) | household | Haushalt | Huushoolt | |
| `Tag` | tag | Schlagwort | Stichwoort | |
| Shop tag (`kind=shop`) | shop | Laden | Laden | |
| `Favorite` | favorite | Favorit | Favorit | |
| `Completion` / mark done | done / mark as done | erledigt / als erledigt markieren | daan / as daan markeren | |
| Overdue | overdue | überfällig | överfällig | |
| Repeat (recurrence) | repeat | wiederholen | wedderhalen | |
| Interval | every N days | alle N Tage | all N Daag | Use plurals |
| `User` | person | Person | Person | UI says "person", code says `User` |
| Avatar (`avatarEmoji`) | avatar | Avatar | Avatar | An emoji; unique per household |
| Nickname | nickname | Spitzname | Ökelnaam | Optional; shown on hover if the person has an avatar |
| `Device` | device | Gerät | Reedschop | |
| Link a device | link device | Gerät verknüpfen | Reedschop verknütten | |
| Repository (code) | shared folder | gemeinsamer Ordner | gemeensam Ordner | UI never says "repository" |
| Sync | sync | synchronisieren | synchroniseren | |
| Statistics | statistics | Statistik | Statistik | |
| Update (self-update) | update | Aktualisierung | Opfrischen | |
| Server address | server address | Serveradresse | Serveradress | Onboarding |
| Local network (Android 17 permission) | local network | lokales Netzwerk | lokaal Nettwark | nds: review |
| Log in | log in | anmelden | anmellen | |
| App password (Nextcloud) | app password | App-Passwort | App-Passwoort | Per device, can be revoked |
| Battery saver mode | battery saver mode | Energiesparmodus | Stroomsparmodus | Android name; macOS: Low Power Mode |
| Sync now | sync now | jetzt synchronisieren | nu synchroniseren | Manual sync |
| Undo | undo | rückgängig machen | trüchnehmen | ADR-0036 |
| Redo | redo | wiederholen | wedder doon | ADR-0036. German as in the system Edit menu; Low German avoids "wedderhalen" (Repeat) |
| Hide done tasks (`hideDone`) | hide done tasks | erledigte Aufgaben ausblenden | daane Opgaven utblennen | List setting, ADR-0021 |
| Change history | changes | Änderungen | Ännern | Task editor, ADR-0020 |
| Remove from this device | remove from this device | von diesem Gerät entfernen | vun dit Reedschop wegnehmen | A folder; the server keeps it |
| Remove | remove | entfernen | wegnehmen | The item leaves a list or this device; nothing is deleted. People screen, attachments |
| Delete | delete | löschen | wegdoon | The item is gone for everyone (with undo) |
| `SyncFrequency` | sync automatically | automatisch synchronisieren | automaatsch synchroniseren | Often, Normal, Rarely, Only when I ask |
| On battery, only on demand | on battery, sync only when I ask | im Akkubetrieb nur auf Wunsch synchronisieren | op Akku blots synchroniseren, wenn ik dat will | Device setting |
| `SendDelay` | send changes after | Änderungen senden nach | Ännern sennen na | Device setting |
| Up to date | up to date | auf dem neuesten Stand | op'n nieesten Stand | Sync status |
| Item (shopping list entry) | item | Artikel | Artikel | UI word for a task in a shopping list |
| Open (not done) | open | offen | apen | "3 open" |
| Sync files | sync files | Sync-Dateien | Sync-Dateien | Files of a shared folder on the server, ADR-0034 |
| Storage on the server | storage on the server | Speicher auf dem Server | Spieker op den Server | Size of the sync files, ADR-0034 |
| Sort | sort | sortieren | sorteren | |
| Manual order | manual order | eigene Reihenfolge | egen Reeg | Sort mode |
| Without tag | without tag | ohne Schlagwort | ahn Stichwoort | Section title |
| Top level | top level | oberste Ebene | bövelste Ebene | Move target |
| Due | due | fällig | fällig | "Due in 2 days" |
| Due date | due date | Fälligkeitsdatum | Fälligkeitsdag | One-time tasks, ADR-0041 |
| Streak | streak | Serie | Reeg | On-time completions of a chore in a row, ADR-0038. "6 times on time in a row" |
| On time | on time | pünktlich | op Tiet | Done by the due date, ADR-0038 |
| Award | award | Auszeichnung | Utteken | ADR-0038. Household awards and "My awards" |
| Skip this time | skip this time | diesmal überspringen | dütmal överspringen | Repeating tasks, ADR-0040 |
| Postpone | postpone | verschieben | verschuven | ADR-0040 |
| Plan the day | plan the day | Tag planen | Dag planen | Card view in All tasks, ADR-0040 |
| Later (Plan the day) | later | später | later | Leaves the task as it is and shows the next card, ADR-0040 |
| After last done (`floating`) | after last done | nach dem letzten Erledigen | na dat letzte Doon | Repeat kind, ADR-0011 |
| On fixed dates (`everyNDays`) | on fixed dates | an festen Terminen | an faste Daag | Repeat kind, ADR-0011 |
| Calendar month | month | Monat | Maand | Repeat unit, keeps the day of the month, ADR-0042 |
| Week rhythm | every N weeks | alle N Wochen | all N Weken | Weekday repeats in every N-th week, ADR-0042 |
| Start (of a repeat) | starts | beginnt | fangt an | Anchor date of a fixed schedule, ADR-0042 |
| Reverse order | reverse order | umgekehrte Reihenfolge | ümdreihte Reeg | Sort menu, ADR-0039 |
| History (completions) | history | Verlauf | Verloop | Task editor |
| Undo | undo | rückgängig | trüchnehmen | Button label; the action is "rückgängig machen" (row above) |
| Repeat | repeat | wiederholen | wedderhalen | Task editor; same as "Repeat (recurrence)" |
| Daily summary | daily summary | tägliche Übersicht | dääglich Översicht | ADR-0013 |
| Notification | notification | Benachrichtigung | Benarichtigung | |
| For me / for everyone | for me / for everyone | für mich / für alle | för mi / för all | Personal override and shared setting |
| Link code | link code | Verknüpfungscode | Verknüttcode | ADR-0015, 6 characters, 15 minutes |
| People and devices | people and devices | Personen und Geräte | Personen un Reedschoppen | Screen title |
| Profile | profile | Profil | Profil | |
| Settings | settings | Einstellungen | Instellen | |
| Who did how much | who did how much | wer hat wie viel erledigt | wokeen hett wo veel daan | Statistics section |
| Times (count) | times | -mal | Maal | "3 times" |
| Clean up old sync files | clean up old sync files | alte Sync-Dateien aufräumen | ole Sync-Dateien oprümen | ADR-0016 |
| Quick add | quick add | schnell hinzufügen | gau tofögen | ADR-0030, tray and widget |
| Add to Tohoop | add to Tohoop | zu Tohoop hinzufügen | to Tohoop tofögen | ADR-0030, share target |
| Item (shopping) | item | Eintrag | Indrag (pl. Indrääg) | ADR-0030 |
| Keep as text | keep as text | als Text behalten | as Text behollen | ADR-0030, quick add chips |
| Speak | speak | sprechen | snacken | ADR-0030, speech input button |
| Folder description | description | Beschreibung | Beschrieven | ADR-0031, shared in tohoop.json |
| All folders | All folders | Alle Ordner | All Ordners | ADR-0032, merged overview |
| Folder mark (look) | mark | Markierung | Markeren | ADR-0032, color and pattern |
| Timer (chore) | timer | Timer | Tiedmeter | ADR-0053, start, pause, resume, finish |
| Tracked time | tracked time | erfasste Zeit | opschreven Tied | ADR-0053, timed stretches of a task |
| Compare time | Compare time | Zeit vergleichen | Tied verglieken | ADR-0053, household setting |
| High scores | high scores | Bestenliste | Bestenlist | ADR-0053, only with Compare time |
