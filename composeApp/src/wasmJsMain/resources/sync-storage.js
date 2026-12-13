(() => {
    const credentialKey = "budgetbuddy.sync.credentials.v1";
    const encode = (value) => btoa(Array.from(new Uint8Array(value), byte => String.fromCharCode(byte)).join(""));
    const decode = (value) => Uint8Array.from(atob(value), char => char.charCodeAt(0));
    const utf8 = new TextEncoder();
    const next = (request) => new Promise((resolve, reject) => {
        request.onsuccess = () => resolve(request.result);
        request.onerror = () => reject(request.error);
    });
    const openVault = () => {
        const request = indexedDB.open("budgetbuddy-sync-vault", 1);
        request.onupgradeneeded = () => request.result.createObjectStore("keys");
        return next(request);
    };
    async function storageKey(create) {
        const db = await openVault();
        try {
            // Prepare a candidate before locking IndexedDB so the transaction stays active.
            const candidate = create ? await crypto.subtle.generateKey({ name: "AES-GCM", length: 256 }, false,
                ["encrypt", "decrypt"]) : null;
            return await new Promise((resolve, reject) => {
                const tx = db.transaction("keys", create ? "readwrite" : "readonly");
                const store = tx.objectStore("keys");
                const request = store.get("credentials");
                let key;
                request.onsuccess = () => {
                    key = request.result || candidate;
                    if (!request.result && candidate) store.put(candidate, "credentials");
                };
                tx.oncomplete = () => key ? resolve(key) : reject(new Error("Missing credential key"));
                tx.onerror = () => reject(tx.error);
                tx.onabort = () => reject(tx.error);
            });
        } finally {
            db.close();
        }
    }
    const automationKey = "budgetbuddy.automation.credentials.v1";
    const operations = {
        async load(slot = credentialKey) {
            const data = localStorage.getItem(slot);
            if (data === null) return null;
            const bytes = decode(data);
            const clear = await crypto.subtle.decrypt({ name: "AES-GCM", iv: bytes.slice(0, 12) },
                await storageKey(false), bytes.slice(12));
            return new TextDecoder().decode(clear);
        },
        async save(value, slot = credentialKey) {
            if (value === null) {
                localStorage.removeItem(slot);
                return null;
            }
            const iv = crypto.getRandomValues(new Uint8Array(12));
            const key = await storageKey(true);
            const cipher = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, key, utf8.encode(value)));
            const data = new Uint8Array(iv.length + cipher.length);
            data.set(iv);
            data.set(cipher, iv.length);
            localStorage.setItem(slot, encode(data));
            return null;
        },
        loadAutomation() { return operations.load(automationKey); },
        saveAutomation(value) { return operations.save(value, automationKey); },
        random(count) {
            return encode(crypto.getRandomValues(new Uint8Array(Number(count))));
        },
        async derive(passphrase, salt) {
            const material = await crypto.subtle.importKey("raw", utf8.encode(passphrase), "PBKDF2", false, ["deriveBits"]);
            return encode(await crypto.subtle.deriveBits({ name: "PBKDF2", salt: decode(salt),
                iterations: 100000, hash: "SHA-256" }, material, 256));
        },
        async hash(value) {
            return encode(await crypto.subtle.digest("SHA-256", decode(value)));
        },
        async seal(key, iv, value) {
            const material = await crypto.subtle.importKey("raw", decode(key), "AES-GCM", false, ["encrypt"]);
            return encode(await crypto.subtle.encrypt({ name: "AES-GCM", iv: decode(iv) }, material, decode(value)));
        },
        async open(key, iv, value) {
            const material = await crypto.subtle.importKey("raw", decode(key), "AES-GCM", false, ["decrypt"]);
            return encode(await crypto.subtle.decrypt({ name: "AES-GCM", iv: decode(iv) }, material, decode(value)));
        },
        async copy(value) {
            await navigator.clipboard.writeText(value);
            return null;
        },
        async paste() {
            return await navigator.clipboard.readText();
        },
    };
    globalThis.budgetBuddySecureSync = (operation, a, b, c, done, failed) => {
        Promise.resolve().then(() => (operation === "load" ? operations.load() : operation === "save" ? operations.save(a) : operations[operation](a, b, c))).then(done, () => failed());
    };
})();
