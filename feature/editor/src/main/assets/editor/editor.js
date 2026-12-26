// Host page for Monaco. The only channel to the app is `devforgeBridge`, which carries
// JSON messages about the open buffers. No file, process or network API is exposed here.
(function () {
  "use strict";

  const CHANGE_DELAY_MS = 250;
  const bridge = window.devforgeBridge;
  const post = (message) => bridge.postMessage(JSON.stringify(message));

  let editor = null;
  const documents = new Map(); // doc -> { doc, fileName, model, subscription }
  let current = null;
  let changeTimer = null;
  let options = {
    fontSize: 14,
    wordWrap: true,
    minimap: "auto",
    tabSize: 4,
    insertSpaces: true,
    lineNumbers: true,
  };
  let findState = {
    query: "",
    matchCase: false,
    wholeWord: false,
    regex: false,
    matches: [],
    index: -1,
  };

  self.MonacoEnvironment = {
    getWorkerUrl: function () {
      return "./monaco/vs/base/worker/workerMain.js";
    },
  };

  function languageFor(fileName) {
    const lower = fileName.toLowerCase();
    const dot = lower.lastIndexOf(".");
    const extension = dot >= 0 ? lower.slice(dot) : "";
    const match = monaco.languages.getLanguages().find(
      (candidate) =>
        (candidate.filenames || []).some((name) => name.toLowerCase() === lower) ||
        (candidate.extensions || []).some((ext) => ext.toLowerCase() === extension),
    );
    return match ? match.id : "plaintext";
  }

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

  function modelUri(doc, fileName) {
    return monaco.Uri.from({ scheme: "file", path: "/" + doc + "/" + fileName });
  }

  function applyModelOptions(model) {
    model.updateOptions({
      tabSize: options.tabSize,
      insertSpaces: options.insertSpaces,
    });
  }

  function openDocument(doc, fileName, text) {
    if (documents.has(doc)) return documents.get(doc);
    const language = languageFor(fileName);
    const model = monaco.editor.createModel(text, language, modelUri(doc, fileName));
    applyModelOptions(model);
    const subscription = model.onDidChangeContent(() => {
      if (!current || current.doc !== doc) return;
      clearTimeout(changeTimer);
      changeTimer = setTimeout(reportChange, CHANGE_DELAY_MS);
    });
    const entry = { doc, fileName, model, subscription };
    documents.set(doc, entry);
    return entry;
  }

  function closeDocument(doc) {
    const entry = documents.get(doc);
    if (!entry) return;
    if (current && current.doc === doc) {
      flushPendingChange();
      editor.setModel(null);
      current = null;
    }
    entry.subscription.dispose();
    entry.model.dispose();
    documents.delete(doc);
  }

  function activate(doc) {
    flushPendingChange();
    const entry = documents.get(doc);
    if (!entry) {
      editor.setModel(null);
      current = null;
      return;
    }
    current = entry;
    editor.setModel(entry.model);
    post({
      type: "opened",
      doc: entry.doc,
      text: entry.model.getValue(),
      language: entry.model.getLanguageId(),
      canUndo: entry.model.canUndo(),
      canRedo: entry.model.canRedo(),
    });
    refreshFind(false);
  }

  function renameDocument(doc, fileName) {
    const entry = documents.get(doc);
    if (!entry) return;
    entry.fileName = fileName;
    monaco.editor.setModelLanguage(entry.model, languageFor(fileName));
    if (current && current.doc === doc) {
      post({
        type: "opened",
        doc: entry.doc,
        text: entry.model.getValue(),
        language: entry.model.getLanguageId(),
        canUndo: entry.model.canUndo(),
        canRedo: entry.model.canRedo(),
      });
    }
  }

  function setTheme(dark) {
    monaco.editor.setTheme(dark ? "devforge-dark" : "devforge-light");
    document.body.classList.toggle("light", !dark);
  }

  function minimapEnabled() {
    if (options.minimap === "on") return true;
    if (options.minimap === "off") return false;
    return window.innerWidth >= 900;
  }

  function applyOptions(next) {
    options = Object.assign(options, next);
    if (!editor) return;
    editor.updateOptions({
      fontSize: options.fontSize,
      wordWrap: options.wordWrap ? "on" : "off",
      minimap: { enabled: minimapEnabled() },
      tabSize: options.tabSize,
      insertSpaces: options.insertSpaces,
      lineNumbers: options.lineNumbers ? "on" : "off",
    });
    documents.forEach((entry) => applyModelOptions(entry.model));
  }

  function save() {
    flushPendingChange();
    if (current) post({ type: "save", doc: current.doc, text: current.model.getValue() });
  }

  function collectMatches() {
    if (!current || !findState.query) return [];
    try {
      return current.model.findMatches(
        findState.query,
        false,
        findState.regex,
        findState.matchCase,
        findState.wholeWord ? "`~!@#$%^&*()-=+[{]}\\|;:'\",.<>/?" : null,
        true,
      );
    } catch (error) {
      return [];
    }
  }

  function reportFind() {
    post({ type: "findResult", matches: findState.matches.length, index: findState.index });
  }

  function revealMatch() {
    const match = findState.matches[findState.index];
    if (!match || !editor) return;
    editor.setSelection(match.range);
    editor.revealRangeInCenter(match.range);
    editor.focus();
  }

  function refreshFind(move) {
    findState.matches = collectMatches();
    if (findState.matches.length === 0) {
      findState.index = -1;
    } else if (move) {
      const position = editor.getPosition();
      let next = 0;
      if (position) {
        next = findState.matches.findIndex((match) =>
          match.range.startLineNumber > position.lineNumber ||
          (match.range.startLineNumber === position.lineNumber &&
            match.range.startColumn >= position.column),
        );
        if (next < 0) next = 0;
      }
      findState.index = next;
      revealMatch();
    } else if (findState.index >= findState.matches.length) {
      findState.index = findState.matches.length - 1;
    }
    reportFind();
  }

  function find(message) {
    findState.query = message.query || "";
    findState.matchCase = !!message.matchCase;
    findState.wholeWord = !!message.wholeWord;
    findState.regex = !!message.regex;
    findState.matches = collectMatches();
    if (!findState.query || findState.matches.length === 0) {
      findState.index = -1;
      reportFind();
      return;
    }
    if (message.backwards) {
      findState.index = findState.index < 0
        ? findState.matches.length - 1
        : (findState.index - 1 + findState.matches.length) % findState.matches.length;
    } else if (message.advance) {
      findState.index = findState.index < 0 ? 0 : (findState.index + 1) % findState.matches.length;
    } else if (findState.index < 0) {
      findState.index = 0;
    } else {
      findState.index = Math.min(findState.index, findState.matches.length - 1);
    }
    revealMatch();
    reportFind();
  }

  function replacementFor(match, replacement, regex) {
    if (!regex) return replacement;
    const text = current.model.getValueInRange(match.range);
    try {
      return text.replace(new RegExp(findState.query, findState.matchCase ? "" : "i"), replacement);
    } catch (error) {
      return replacement;
    }
  }

  function replace(message) {
    findState.query = message.query || "";
    findState.matchCase = !!message.matchCase;
    findState.wholeWord = !!message.wholeWord;
    findState.regex = !!message.regex;
    findState.matches = collectMatches();
    if (!current || findState.matches.length === 0) {
      findState.index = -1;
      reportFind();
      return;
    }
    if (message.all) {
      const edits = findState.matches.map((match) => ({
        range: match.range,
        text: replacementFor(match, message.replacement || "", findState.regex),
      }));
      editor.executeEdits("devforge-replace", edits);
    } else {
      if (findState.index < 0) findState.index = 0;
      const match = findState.matches[findState.index];
      editor.executeEdits("devforge-replace", [{
        range: match.range,
        text: replacementFor(match, message.replacement || "", findState.regex),
      }]);
    }
    findState.matches = collectMatches();
    if (findState.matches.length === 0) findState.index = -1;
    else findState.index = Math.min(Math.max(findState.index, 0), findState.matches.length - 1);
    if (findState.index >= 0) revealMatch();
    reportFind();
  }

  function sync(message) {
    flushPendingChange();
    const keep = new Set((message.documents || []).map((document) => document.doc));
    Array.from(documents.keys()).forEach((doc) => {
      if (!keep.has(doc)) closeDocument(doc);
    });
    (message.documents || []).forEach((document) => {
      const existing = documents.get(document.doc);
      if (!existing) openDocument(document.doc, document.fileName, document.text);
      else if (existing.fileName !== document.fileName) renameDocument(document.doc, document.fileName);
    });
    if (message.activeDoc) activate(message.activeDoc);
    else {
      editor.setModel(null);
      current = null;
    }
  }

  function handle(message) {
    switch (message.type) {
      case "sync":
        sync(message);
        break;
      case "theme":
        setTheme(message.dark);
        break;
      case "options":
        applyOptions(message);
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
      case "find":
        find(message);
        break;
      case "replace":
        replace(message);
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
      editContext: false,
      fontSize: options.fontSize,
      lineNumbersMinChars: 3,
      minimap: { enabled: minimapEnabled() },
      scrollBeyondLastLine: false,
      fixedOverflowWidgets: true,
      renderWhitespace: "selection",
      bracketPairColorization: { enabled: true },
      autoIndent: "full",
      folding: true,
      wordWrap: options.wordWrap ? "on" : "off",
      tabSize: options.tabSize,
      insertSpaces: options.insertSpaces,
      find: { addExtraSpaceOnTop: false, seedSearchStringFromSelection: "selection" },
    });
    editor.addCommand(monaco.KeyMod.CtrlCmd | monaco.KeyCode.KeyS, save);
    editor.addCommand(monaco.KeyMod.CtrlCmd | monaco.KeyCode.KeyF, () => {
      post({ type: "findShortcut" });
    });
    editor.addCommand(monaco.KeyMod.CtrlCmd | monaco.KeyCode.KeyH, () => {
      post({ type: "findShortcut" });
    });
    window.addEventListener("resize", () => applyOptions({}));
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
