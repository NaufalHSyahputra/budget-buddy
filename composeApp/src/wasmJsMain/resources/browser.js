(() => {
    let sqlite;
    const databaseKey = "financial-gps.sqlite.v1";

    function toBase64(bytes) {
        let binary = "";
        for (let offset = 0; offset < bytes.length; offset += 0x4000) {
            binary += String.fromCharCode(...bytes.subarray(offset, offset + 0x4000));
        }
        return btoa(binary);
    }

    function fromBase64(value) {
        return Uint8Array.from(atob(value), (character) => character.charCodeAt(0));
    }

    globalThis.fgps = {
        initialize(ready, failed) {
            if (!navigator.locks) {
                failed("Open BudgetBuddy over HTTPS or localhost in a browser with Web Locks.");
                return;
            }
            navigator.locks.request("financial-gps-db", { ifAvailable: true }, async (lock) => {
                if (!lock) {
                    failed("BudgetBuddy is already open in another tab. Close it and reload this page.");
                    return;
                }
                sqlite = await initSqlJs({
                    locateFile: (name) => new URL("sqlite/" + name, document.baseURI).href,
                });
                ready();
                // The browser releases this lock when the tab closes.
                await new Promise(() => {});
            }).catch((error) => failed(error?.message || "Could not open the local database."));
        },
        load: () => localStorage.getItem(databaseKey),
        save: (value) => localStorage.setItem(databaseKey, value),
        open: (bytes) => new sqlite.Database(bytes ? fromBase64(bytes) : undefined),
        prepare: (database, sql) => ({ database, sql, args: [], integers: new Set() }),
        bind(statement, index, kind, value) {
            // Bind signed 64-bit integers as decimal text and cast at the SQLite boundary.
            if (kind === "integer") statement.integers.add(index);
            statement.args[index - 1] = kind === "integer" ? value
                : kind === "real" ? Number(value)
                : kind === "blob" ? fromBase64(value)
                : kind === "null" ? null : value;
        },
        step(statement) {
            if (!statement.query) {
                let index = 0;
                // SQLDelight emits positional parameters. Skip quoted literals, identifiers and comments.
                const placeholders = /'(?:''|[^'])*'|"(?:""|[^"])*"|`[^`]*`|\[[^\]]*\]|--[^\n]*|\/\*[\s\S]*?\*\/|\?/g;
                const sql = statement.sql.replace(placeholders, (token) =>
                    token === "?" && statement.integers.has(++index) ? "CAST(? AS INTEGER)" : token);
                statement.query = statement.database.prepare(sql);
                if (statement.args.length) statement.query.bind(statement.args);
            }
            if (!statement.query.step()) return false;
            statement.row = statement.query.get(null, { useBigInt: true });
            return true;
        },
        free: (statement) => { if (statement.query) statement.query.free(); },
        value: (statement, index, blob) =>
            blob ? toBase64(statement.row[index]) : String(statement.row[index]),
        snapshot: (database) => toBase64(database.export()),
        pickFile(selected, cancelled, failed) {
            const input = document.createElement("input");
            input.type = "file";
            input.accept = ".db,.sqlite";
            input.hidden = true;
            document.body.append(input);
            input.addEventListener("cancel", () => { input.remove(); cancelled(); }, { once: true });
            input.addEventListener("change", async () => {
                const file = input.files[0];
                input.remove();
                if (!file) { cancelled(); return; }
                try {
                    selected(file.name, toBase64(new Uint8Array(await file.arrayBuffer())));
                } catch (error) {
                    failed();
                }
            }, { once: true });
            input.click();
        },
        download(name, mime, bytes) {
            const url = URL.createObjectURL(new Blob([fromBase64(bytes)], { type: mime }));
            const link = document.createElement("a");
            link.href = url;
            link.download = name;
            document.body.append(link);
            link.click();
            link.remove();
            setTimeout(() => URL.revokeObjectURL(url), 60_000);
        },
        notificationPermission: () => typeof Notification === "undefined" ? "denied" : Notification.permission,
        requestNotifications(result) {
            if (typeof Notification === "undefined") { result("denied"); return; }
            Notification.requestPermission().then(result).catch(() => result("denied"));
        },
        notify(title, body, clicked) {
            if (this.notificationPermission() !== "granted" || document.visibilityState !== "visible") return;
            try {
                const notice = new Notification(title, { body });
                notice.onclick = () => { window.focus(); notice.close(); clicked(); };
            } catch (error) {
                // Mobile browsers can require service-worker notifications.
                navigator.serviceWorker?.ready.then((worker) => worker.showNotification(title, { body }))
                    .catch(() => {});
            }
        },
    };
})();
