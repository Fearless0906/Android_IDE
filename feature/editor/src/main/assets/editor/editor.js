// Host page for Monaco. The only channel to the app is `devforgeBridge`, which carries
// JSON messages about the open buffer. No file, process or network API is exposed here.
(function () {
  "use strict";

  const CHANGE_DELAY_MS = 250;
  const bridge = window.devforgeBridge;
  const post = (message) => bridge.postMessage(JSON.stringify(message));

  let editor = null;
  let current = null; // { doc, model, subscription }
  let changeTimer = null;

  function reportChange() {
    clearTimeout(changeTimer);
    changeTimer = null;
    if (!current) return;
    const model = current.model;
    post({
      type: "change",
      doc: current.doc,
      text: model.getValue(),
      canUndo: model.canUndo(),
      canRedo: model.canRedo(),
    });
  }

  function flushPendingChange() {
    if (changeTimer !== null) reportChange();
  }

  function closeDocument() {
    flushPendingChange();
    if (!current) return;
    current.subscription.dispose();
    editor.setModel(null);
    current.model.dispose();
    current = null;
  }

  // The file name in the model URI lets Monaco pick the language from the extension.
  function modelUri(doc, fileName) {
    return monaco.Uri.from({ scheme: "file", path: "/" + doc + "/" + fileName });
  }

  function openDocument(doc, fileName, text) {
    closeDocument();
    const model = monaco.editor.createModel(text, undefined, modelUri(doc, fileName));
    const subscription = model.onDidChangeContent(() => {
      clearTimeout(changeTimer);
      changeTimer = setTimeout(reportChange, CHANGE_DELAY_MS);
    });
    current = { doc, model, subscription };
    editor.setModel(model);
    // Monaco normalises mixed line endings, so report the text it will actually hold.
    post({ type: "opened", doc, text: model.getValue(), language: model.getLanguageId() });
  }

  function renameDocument(fileName) {
    if (!current) return;
    const extension = "." + fileName.split(".").pop().toLowerCase();
    const language = monaco.languages.getLanguages().find(
      (candidate) =>
        (candidate.filenames || []).includes(fileName) ||
        (candidate.extensions || []).includes(extension),
    );
    monaco.editor.setModelLanguage(current.model, language ? language.id : "plaintext");
  }

  function setTheme(dark) {
    monaco.editor.setTheme(dark ? "devforge-dark" : "devforge-light");
    document.body.classList.toggle("light", !dark);
  }

  function save() {
    flushPendingChange();
    if (current) post({ type: "save", doc: current.doc, text: current.model.getValue() });
  }

  function handle(message) {
    switch (message.type) {
      case "open":
        openDocument(message.doc, message.fileName, message.text);
        break;
      case "close":
        closeDocument();
        break;
      case "rename":
        renameDocument(message.fileName);
        break;
      case "theme":
        setTheme(message.dark);
        break;
      case "undo":
      case "redo":
        editor.trigger("devforge", message.type, null);
        editor.focus();
        break;
      case "save":
        save();
        break;
      case "flush":
        flushPendingChange();
        post({ type: "flushed", id: message.id });
        break;
    }
  }

  function defineThemes() {
    monaco.editor.defineTheme("devforge-dark", {
      base: "vs-dark",
      inherit: true,
      rules: [],
      colors: {
        "editor.background": "#111318",
        "editor.foreground": "#F4F6FA",
        "editorLineNumber.foreground": "#5C6678",
        "editorLineNumber.activeForeground": "#9BA5B4",
        "editorCursor.foreground": "#4F8CFF",
        "editorWidget.background": "#202630",
        "editor.lineHighlightBackground": "#191D24",
      },
    });
    monaco.editor.defineTheme("devforge-light", {
      base: "vs",
      inherit: true,
      rules: [],
      colors: {},
    });
  }

  function start() {
    defineThemes();
    editor = monaco.editor.create(document.getElementById("editor"), {
      model: null,
      theme: "devforge-dark",
      automaticLayout: true,
      // The hidden-textarea input path is the reliable one with Android keyboards.
      editContext: false,
      fontSize: 14,
      lineNumbersMinChars: 3,
      minimap: { enabled: window.innerWidth >= 900 },
      scrollBeyondLastLine: false,
      fixedOverflowWidgets: true,
      renderWhitespace: "selection",
      bracketPairColorization: { enabled: true },
      autoIndent: "full",
      folding: true,
    });
    editor.addCommand(monaco.KeyMod.CtrlCmd | monaco.KeyCode.KeyS, save);
    bridge.onmessage = (event) => handle(JSON.parse(event.data));
    post({ type: "ready" });
  }

  window.addEventListener("error", (event) => {
    if (!editor) post({ type: "error", message: String(event.message) });
  });

  require.config({ paths: { vs: "monaco/vs" } });
  require(["vs/editor/editor.main"], start, (error) => {
    post({ type: "error", message: String(error && error.message ? error.message : error) });
  });
})();
