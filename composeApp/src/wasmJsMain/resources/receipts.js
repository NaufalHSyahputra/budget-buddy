(() => {
    const assets = new URL("./ocr/", document.baseURI);

    function toBase64(bytes) {
        let binary = "";
        for (let offset = 0; offset < bytes.length; offset += 0x4000) {
            binary += String.fromCharCode(...bytes.subarray(offset, offset + 0x4000));
        }
        return btoa(binary);
    }

    function fromBase64(data) {
        return Uint8Array.from(atob(data), (char) => char.charCodeAt(0));
    }

    function imageFile(file) {
        return file && (file.type.startsWith("image/") || /\.(png|jpe?g|webp)$/i.test(file.name || ""));
    }

    function isEditing(event) {
        return event.composedPath().some((element) =>
            element instanceof HTMLInputElement || element instanceof HTMLTextAreaElement || element.isContentEditable);
    }

    async function deliverFile(file, limit, deliver, failed) {
        let bytes;
        try {
            if (!imageFile(file) || file.size === 0 || file.size > limit) throw new Error("Invalid receipt image");
            bytes = new Uint8Array(await file.arrayBuffer());
            deliver(toBase64(bytes));
        } catch (error) {
            failed();
        } finally {
            bytes?.fill(0);
        }
    }

    async function scaledBlob(bytes, max) {
        const image = await createImageBitmap(new Blob([bytes]), { imageOrientation: "from-image" });
        const canvas = new OffscreenCanvas(
            Math.max(1, Math.floor(image.width * Math.min(1, max / Math.max(image.width, image.height)))),
            Math.max(1, Math.floor(image.height * Math.min(1, max / Math.max(image.width, image.height)))),
        );
        try {
            const ctx = canvas.getContext("2d", { alpha: false });
            ctx.fillStyle = "#fff";
            ctx.fillRect(0, 0, canvas.width, canvas.height);
            ctx.drawImage(image, 0, 0, canvas.width, canvas.height);
            return { blob: await canvas.convertToBlob({ type: "image/png" }), width: canvas.width, height: canvas.height };
        } finally {
            image.close();
            canvas.width = canvas.height = 1;
        }
    }

    function listen(limit, deliver, failed, documentReady) {
        const controller = new AbortController();
        const options = { signal: controller.signal, capture: true };
        const fileDrop = (event) => Array.from(event.dataTransfer?.types || []).includes("Files");
        window.addEventListener("dragover", (event) => {
            if (fileDrop(event)) {
                event.preventDefault();
                event.dataTransfer.dropEffect = "copy";
            }
        }, options);
        window.addEventListener("drop", (event) => {
            if (!fileDrop(event)) return;
            event.preventDefault();
            const file = Array.from(event.dataTransfer.files).find(file => imageFile(file) || statementFile(file));
            if (imageFile(file)) deliverFile(file, limit, deliver, failed);
            else if (statementFile(file)) deliverDocument(file, documentReady, failed);
        }, options);
        window.addEventListener("paste", async (event) => {
            if (isEditing(event)) return;
            const items = Array.from(event.clipboardData?.items || []);
            const file = items.find((item) => item.kind === "file" && item.type.startsWith("image/"))?.getAsFile();
            if (file) {
                event.preventDefault();
                deliverFile(file, limit, deliver, failed);
            } else if (!items.length && navigator.clipboard?.read) {
                const entries = await navigator.clipboard.read().catch(() => []);
                for (const item of entries) {
                    const type = item.types.find((key) => key.startsWith("image/"));
                    if (type) {
                        const blob = await item.getType(type).catch(() => null);
                        if (blob) deliverFile(blob, limit, deliver, failed);
                        break;
                    }
                }
            }
        }, options);
        return () => controller.abort();
    }

    function pick(limit, deliver, failed) {
        const input = document.createElement("input");
        input.type = "file";
        input.accept = "image/*";
        input.hidden = true;
        document.body.append(input);
        input.addEventListener("cancel", () => input.remove(), { once: true });
        input.addEventListener("change", () => {
            const file = input.files[0];
            input.remove();
            if (file) deliverFile(file, limit, deliver, failed);
        }, { once: true });
        try {
            if (input.showPicker) input.showPicker();
            else input.click();
        } catch (error) {
            // A PWA shortcut lacks transient user activation. The wizard exposes Scan Receipt for that click.
            input.remove();
        }
    }

    function resize(base64, max, complete, failed) {
        let cancelled = false;
        const bytes = fromBase64(base64);
        scaledBlob(bytes, max)
            .then(({ blob }) => blob.arrayBuffer())
            .then((buffer) => {
                const result = new Uint8Array(buffer);
                try {
                    if (!cancelled) complete(toBase64(result));
                } finally {
                    result.fill(0);
                }
            })
            .catch((error) => { if (!cancelled) failed(error.message); })
            .finally(() => bytes.fill(0));
        return () => { cancelled = true; };
    }

    function recognize(base64, max, emit, complete, failed) {
        let cancelled = false;
        let worker;
        async function run() {
            const bytes = fromBase64(base64);
            try {
                const { blob, width, height } = await scaledBlob(bytes, max);
                bytes.fill(0);
                if (cancelled) return;
                worker = await Tesseract.createWorker(["eng", "ind"], 1, {
                    workerPath: new URL("worker.min.js", assets).href,
                    corePath: assets.href,
                    langPath: assets.href,
                    workerBlobURL: false,
                    cacheMethod: "none",
                });
                if (cancelled) return;
                await worker.setParameters({ tessedit_pageseg_mode: "3", user_defined_dpi: "150" });
                const { data } = await worker.recognize(blob, {}, { blocks: true });
                if (cancelled) return;
                const normalized = (value, dimension) => Math.min(1, Math.max(0, value / dimension));
                for (const block of data.blocks || []) {
                    for (const paragraph of block.paragraphs) {
                        for (const line of paragraph.lines) {
                            const { x0, y0, x1, y1 } = line.bbox;
                            emit(line.text.trim(), normalized(x0, width), normalized(y0, height),
                                normalized(x1, width), normalized(y1, height), line.confidence == null ? -1 : line.confidence / 100);
                        }
                    }
                }
                complete();
            } catch (error) {
                if (!cancelled) failed(error.message || "Receipt OCR failed");
            } finally {
                bytes.fill(0);
                if (worker) await worker.terminate().catch(() => {});
            }
        }
        run();
        return () => {
            cancelled = true;
            if (worker) worker.terminate().catch(() => {});
        };
    }

    function statementFile(file) {
        return file && /\.(pdf|csv)$/i.test(file.name || "");
    }

    async function deliverDocument(file, deliver, failed) {
        let bytes;
        try {
            if (file.size <= 0 || file.size > 20 * 1024 * 1024) throw new Error("Receipt or statement is too large");
            bytes = new Uint8Array(await file.arrayBuffer());
            deliver(file.name, toBase64(bytes));
        } catch {
            failed();
        } finally {
            bytes?.fill(0);
        }
    }

    function pickDocument(deliver, failed) {
        const input = document.createElement("input");
        input.type = "file";
        input.accept = ".pdf,.csv,application/pdf,text/csv";
        input.hidden = true;
        document.body.append(input);
        input.addEventListener("cancel", () => input.remove(), { once: true });
        input.addEventListener("change", () => {
            const file = input.files[0];
            input.remove();
            if (statementFile(file)) deliverDocument(file, deliver, failed);
        }, { once: true });
        input.click();
    }

    function readPdf(data, deliver, failed) {
        let loadingTask;
        let canceled = false;
        (async () => {
            try {
                const library = await import("./pdf/pdf.min.mjs");
                if (canceled) return;
                library.GlobalWorkerOptions.workerSrc = new URL("./pdf/pdf.worker.min.mjs", document.baseURI).href;
                loadingTask = library.getDocument({ data: fromBase64(data), isEvalSupported: false,
                    disableFontFace: true, enableXfa: false, useSystemFonts: false });
                const pdf = await loadingTask.promise;
                const pages = [];
                for (let index = 1; index <= Math.min(pdf.numPages, 20); index++) {
                    if (canceled) return;
                    const page = await pdf.getPage(index);
                    const { items } = await page.getTextContent();
                    const lines = [];
                    let lastY, row = [];
                    for (const item of items) {
                        if (!("str" in item)) continue;
                        const y = item.transform[5];
                        if (lastY != null && Math.abs(y - lastY) > 2 && row.length) lines.push(row.splice(0).join(" "));
                        row.push(item.str);
                        if (item.hasEOL) lines.push(row.splice(0).join(" "));
                        lastY = y;
                    }
                    if (row.length) lines.push(row.join(" "));
                    pages.push(lines.join("\n"));
                    page.cleanup();
                }
                if (!canceled) deliver(pages.join("\n").slice(0, 200000));
            } catch {
                if (!canceled) failed("Couldn’t extract text from this PDF");
            } finally {
                await loadingTask?.destroy().catch(() => {});
            }
        })();
        return () => { canceled = true; loadingTask?.destroy().catch(() => {}); };
    }

    globalThis.fgpsReceipts = {
        listen, pick, resize, recognize, pickDocument, readPdf,
        clearRoute() {
            const url = new URL(window.location.href);
            for (const key of ["action", "route", "type", "id"]) url.searchParams.delete(key);
            history.replaceState(history.state, "", url);
        },
        syncShortcuts(snapshot) {
            const dark = snapshot.themeMode === "dark" ||
                (snapshot.themeMode === "system" && matchMedia("(prefers-color-scheme: dark)").matches);
            document.documentElement.dataset.theme = dark ? "dark" : "light";
            document.documentElement.style.colorScheme = dark ? "dark" : "light";
            localStorage.setItem("financial-gps.shortcuts.v1", JSON.stringify(snapshot));
        },
    };
})();
