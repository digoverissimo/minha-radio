// Minha Rádio para Mac — ícone na barra de menus que abre o rádio.
// Compilado automaticamente pelo GitHub (ver .github/workflows/mac-app.yml).
import Cocoa
import WebKit
import Carbon.HIToolbox
import ServiceManagement

let siteURL = URL(string: "https://digoverissimo.github.io/minha-radio/?app=mac")!
let siteHost = "digoverissimo.github.io"

// Estado que o rádio envia para o app
struct RadioState {
    var on = false
    var busy = false
    var name = ""
    var song = ""
    var bank = "A"
    var slots: [(label: String, name: String, index: Int)] = []
}

final class AppDelegate: NSObject, NSApplicationDelegate, NSWindowDelegate, NSMenuDelegate, NSPopoverDelegate,
                         WKNavigationDelegate, WKUIDelegate, WKScriptMessageHandler, WKDownloadDelegate {
    var statusItem: NSStatusItem!
    var popover: NSPopover!
    var popoverVC: NSViewController!
    var webView: WKWebView!
    var bigWindow: NSWindow?
    var state = RadioState()
    var hotKeyRefs: [EventHotKeyRef?] = []
    var pendingTitle = false
    var showTitleInBar: Bool {
        get { UserDefaults.standard.object(forKey: "mostrarMusicaNaBarra") as? Bool ?? true }
        set { UserDefaults.standard.set(newValue, forKey: "mostrarMusicaNaBarra") }
    }

    // ---------- arranque ----------
    func applicationDidFinishLaunching(_ notification: Notification) {
        let config = WKWebViewConfiguration()
        config.mediaTypesRequiringUserActionForPlayback = []
        config.websiteDataStore = .default()
        config.userContentController.add(self, name: "radio")
        config.preferences.setValue(true, forKey: "developerExtrasEnabled")

        webView = WKWebView(frame: NSRect(x: 0, y: 0, width: 400, height: 680), configuration: config)
        webView.navigationDelegate = self
        webView.uiDelegate = self
        webView.allowsBackForwardNavigationGestures = false
        webView.customUserAgent = nil
        webView.load(URLRequest(url: siteURL))

        popoverVC = NSViewController()
        popoverVC.view = webView
        popover = NSPopover()
        popover.contentViewController = popoverVC
        popover.contentSize = NSSize(width: 400, height: 680)
        popover.behavior = .transient
        popover.animates = true
        popover.delegate = self

        statusItem = NSStatusBar.system.statusItem(withLength: NSStatusItem.variableLength)
        if let button = statusItem.button {
            button.target = self
            button.action = #selector(statusClicked(_:))
            button.sendAction(on: [.leftMouseUp, .rightMouseUp])
        }
        updateStatusIcon()
        registerHotKeys()
    }

    func popoverDidClose(_ notification: Notification) {
        if pendingTitle { pendingTitle = false; updateStatusIcon() }
    }

    func applicationShouldHandleReopen(_ sender: NSApplication, hasVisibleWindows flag: Bool) -> Bool {
        showPopover()
        return true
    }

    // ---------- ícone da barra de menus ----------
    func updateStatusIcon() {
        guard let button = statusItem.button else { return }
        let symbol = state.on ? "dot.radiowaves.left.and.right" : "radio"
        let image = NSImage(systemSymbolName: symbol, accessibilityDescription: "Minha Rádio")
        image?.isTemplate = true
        button.image = image
        // nome da música (ou da rádio) ao lado do ícone, como no Spotify.
        // Com a janelinha aberta não muda a largura do ícone, senão a janelinha salta de sítio.
        if popover != nil && popover.isShown { pendingTitle = true; return }
        let text = state.song.isEmpty ? state.name : state.song
        if showTitleInBar && state.on && !text.isEmpty {
            let short = text.count > 26 ? String(text.prefix(25)) + "…" : text
            button.imagePosition = .imageLeft
            button.attributedTitle = NSAttributedString(string: " " + short, attributes: [
                .font: NSFont.menuBarFont(ofSize: 0),
                .baselineOffset: 0.5
            ])
        } else {
            button.imagePosition = .imageOnly
            button.title = ""
        }
        var tip = "Minha Rádio"
        if !state.name.isEmpty { tip = state.name + (state.on ? " — no ar" : " — desligado") }
        if !state.song.isEmpty { tip += "\n♪ " + state.song }
        button.toolTip = tip + "\n⌥⌘R abre · ⌥⌘P liga/desliga"
    }

    @objc func statusClicked(_ sender: NSStatusBarButton) {
        let event = NSApp.currentEvent
        if event?.type == .rightMouseUp || event?.modifierFlags.contains(.control) == true {
            showMenu()
        } else {
            togglePopover()
        }
    }

    func togglePopover() {
        if popover.isShown { popover.performClose(nil) } else { showPopover() }
    }

    func showPopover() {
        if let w = bigWindow, w.isVisible {
            NSApp.activate(ignoringOtherApps: true)
            w.makeKeyAndOrderFront(nil)
            return
        }
        guard let button = statusItem.button else { return }
        if popoverVC.view !== webView { popoverVC.view = webView }
        NSApp.activate(ignoringOtherApps: true)
        popover.show(relativeTo: button.bounds, of: button, preferredEdge: .minY)
        popover.contentViewController?.view.window?.makeKey()
    }

    // ---------- menu (clique direito) ----------
    func showMenu() {
        let menu = NSMenu()
        menu.delegate = self
        let header = NSMenuItem(title: state.name.isEmpty ? "Minha Rádio" : state.name, action: nil, keyEquivalent: "")
        header.isEnabled = false
        menu.addItem(header)
        if !state.song.isEmpty {
            let song = NSMenuItem(title: "♪ " + state.song, action: nil, keyEquivalent: "")
            song.isEnabled = false
            menu.addItem(song)
        }
        menu.addItem(.separator())
        menu.addItem(item(state.on || state.busy ? "Desligar" : "Ligar", #selector(togglePlay), "p", [.command, .option]))
        menu.addItem(item("Rádio seguinte", #selector(nextStation)))
        menu.addItem(item("Rádio anterior", #selector(prevStation)))

        if !state.slots.isEmpty {
            menu.addItem(.separator())
            let title = NSMenuItem(title: "Memórias · banco \(state.bank)", action: nil, keyEquivalent: "")
            title.isEnabled = false
            menu.addItem(title)
            for slot in state.slots {
                let it = item("\(slot.label)  \(slot.name)", #selector(playSlot(_:)))
                it.tag = slot.index
                if state.on && slot.name == state.name { it.state = .on }
                menu.addItem(it)
            }
        }

        menu.addItem(.separator())
        menu.addItem(item("Abrir o rádio", #selector(openPopoverFromMenu), "r", [.command, .option]))
        menu.addItem(item("Abrir em janela grande", #selector(openBigWindow)))
        let title = item("Mostrar a música na barra", #selector(toggleTitle))
        title.state = showTitleInBar ? .on : .off
        menu.addItem(title)
        let login = item("Abrir ao iniciar sessão", #selector(toggleLogin))
        login.state = SMAppService.mainApp.status == .enabled ? .on : .off
        menu.addItem(login)
        menu.addItem(item("Recarregar", #selector(reloadPage)))
        menu.addItem(.separator())
        menu.addItem(item("Sair do Minha Rádio", #selector(quit), "q", [.command]))

        statusItem.menu = menu
        statusItem.button?.performClick(nil)
        statusItem.menu = nil
    }

    func item(_ title: String, _ action: Selector, _ key: String = "", _ mods: NSEvent.ModifierFlags = []) -> NSMenuItem {
        let it = NSMenuItem(title: title, action: action, keyEquivalent: key)
        it.keyEquivalentModifierMask = mods
        it.target = self
        return it
    }

    // ---------- comandos para o rádio ----------
    func js(_ code: String) {
        webView.evaluateJavaScript("window.minhaRadio && window.minhaRadio.\(code)", completionHandler: nil)
    }
    @objc func togglePlay() { js("toggle()") }
    @objc func nextStation() { js("next()") }
    @objc func prevStation() { js("prev()") }
    @objc func playSlot(_ sender: NSMenuItem) { js("slot(\(sender.tag))") }
    @objc func openPopoverFromMenu() { DispatchQueue.main.async { self.showPopover() } }
    @objc func reloadPage() { webView.reload() }
    @objc func quit() { NSApp.terminate(nil) }

    @objc func toggleTitle() { showTitleInBar.toggle(); updateStatusIcon() }

    @objc func toggleLogin() {
        do {
            if SMAppService.mainApp.status == .enabled { try SMAppService.mainApp.unregister() }
            else { try SMAppService.mainApp.register() }
        } catch {
            let alert = NSAlert()
            alert.messageText = "Não foi possível mudar o arranque automático"
            alert.informativeText = "Abra Definições do Sistema → Geral → Itens de início de sessão e adicione o Minha Rádio."
            alert.runModal()
        }
    }

    // ---------- janela grande ----------
    @objc func openBigWindow() {
        popover.performClose(nil)
        if bigWindow == nil {
            let w = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 1240, height: 820),
                             styleMask: [.titled, .closable, .miniaturizable, .resizable, .fullSizeContentView],
                             backing: .buffered, defer: false)
            w.title = "Minha Rádio"
            w.titlebarAppearsTransparent = true
            w.isReleasedWhenClosed = false
            w.minSize = NSSize(width: 380, height: 560)
            w.backgroundColor = NSColor(red: 0.03, green: 0.035, blue: 0.043, alpha: 1)
            w.center()
            w.setFrameAutosaveName("MinhaRadioJanela")
            w.delegate = self
            bigWindow = w
        }
        DispatchQueue.main.async {
            self.popoverVC.view = NSView()               // solta o rádio do popover
            self.bigWindow?.contentView = self.webView    // o áudio continua a tocar
            NSApp.setActivationPolicy(.regular)           // mostra no Dock enquanto a janela está aberta
            NSApp.activate(ignoringOtherApps: true)
            self.bigWindow?.makeKeyAndOrderFront(nil)
        }
    }

    func windowWillClose(_ notification: Notification) {
        guard (notification.object as? NSWindow) === bigWindow else { return }
        bigWindow?.contentView = NSView()
        popoverVC.view = webView                          // volta para o popover
        NSApp.setActivationPolicy(.accessory)
    }

    // ---------- atalhos globais ⌥⌘R (abrir) e ⌥⌘P (ligar/desligar) ----------
    func registerHotKeys() {
        var spec = EventTypeSpec(eventClass: OSType(kEventClassKeyboard), eventKind: UInt32(kEventHotKeyPressed))
        let me = Unmanaged.passUnretained(self).toOpaque()
        InstallEventHandler(GetApplicationEventTarget(), { _, event, userData -> OSStatus in
            var hk = EventHotKeyID()
            GetEventParameter(event, EventParamName(kEventParamDirectObject), EventParamType(typeEventHotKeyID),
                              nil, MemoryLayout<EventHotKeyID>.size, nil, &hk)
            let app = Unmanaged<AppDelegate>.fromOpaque(userData!).takeUnretainedValue()
            DispatchQueue.main.async { app.hotKeyPressed(hk.id) }
            return noErr
        }, 1, &spec, me, nil)
        registerHotKey(id: 1, keyCode: kVK_ANSI_R)
        registerHotKey(id: 2, keyCode: kVK_ANSI_P)
        registerHotKey(id: 3, keyCode: kVK_RightArrow)
        registerHotKey(id: 4, keyCode: kVK_LeftArrow)
    }

    func registerHotKey(id: UInt32, keyCode: Int) {
        var ref: EventHotKeyRef?
        let hkID = EventHotKeyID(signature: OSType(0x4D524144), id: id) // "MRAD"
        RegisterEventHotKey(UInt32(keyCode), UInt32(cmdKey | optionKey), hkID, GetApplicationEventTarget(), 0, &ref)
        hotKeyRefs.append(ref)
    }

    func hotKeyPressed(_ id: UInt32) {
        switch id {
        case 1: togglePopover()
        case 2: togglePlay()
        case 3: nextStation()
        case 4: prevStation()
        default: break
        }
    }

    // ---------- mensagens do rádio ----------
    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let d = message.body as? [String: Any] else { return }
        state.on = d["on"] as? Bool ?? false
        state.busy = d["busy"] as? Bool ?? false
        state.name = d["name"] as? String ?? ""
        state.song = d["song"] as? String ?? ""
        state.bank = d["bank"] as? String ?? "A"
        if let list = d["slots"] as? [[String: Any]] {
            state.slots = list.compactMap { s in
                guard let label = s["label"] as? String, let name = s["name"] as? String,
                      let index = s["index"] as? Int else { return nil }
                return (label, name, index)
            }
        }
        updateStatusIcon()
    }

    // ---------- links para fora (Spotify, site da rádio) abrem no navegador ----------
    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                 decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        if action.shouldPerformDownload { decisionHandler(.download); return }
        if let url = action.request.url, let host = url.host, host != siteHost,
           action.navigationType == .linkActivated || action.targetFrame == nil {
            NSWorkspace.shared.open(url)
            decisionHandler(.cancel)
            return
        }
        decisionHandler(.allow)
    }

    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                 for action: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        if let url = action.request.url { NSWorkspace.shared.open(url) }
        return nil
    }

    // ---------- importar cópia de segurança (escolher arquivo) ----------
    func webView(_ webView: WKWebView, runOpenPanelWith parameters: WKOpenPanelParameters,
                 initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping ([URL]?) -> Void) {
        let panel = NSOpenPanel()
        panel.allowsMultipleSelection = parameters.allowsMultipleSelection
        panel.canChooseDirectories = false
        panel.begin { result in completionHandler(result == .OK ? panel.urls : nil) }
    }

    // ---------- exportar cópia de segurança (vai para Transferências) ----------
    func webView(_ webView: WKWebView, navigationAction: WKNavigationAction, didBecome download: WKDownload) {
        download.delegate = self
    }
    func webView(_ webView: WKWebView, navigationResponse: WKNavigationResponse, didBecome download: WKDownload) {
        download.delegate = self
    }
    func download(_ download: WKDownload, decideDestinationUsing response: URLResponse,
                  suggestedFilename: String, completionHandler: @escaping (URL?) -> Void) {
        let folder = FileManager.default.urls(for: .downloadsDirectory, in: .userDomainMask).first!
        var target = folder.appendingPathComponent(suggestedFilename)
        var n = 2
        while FileManager.default.fileExists(atPath: target.path) {
            let base = (suggestedFilename as NSString).deletingPathExtension
            let ext = (suggestedFilename as NSString).pathExtension
            target = folder.appendingPathComponent("\(base) \(n).\(ext)")
            n += 1
        }
        completionHandler(target)
    }
    func downloadDidFinish(_ download: WKDownload) {}
    func download(_ download: WKDownload, didFailWithError error: Error, resumeData: Data?) {}
}

let app = NSApplication.shared
let delegate = AppDelegate()
app.delegate = delegate
app.setActivationPolicy(.accessory)   // só na barra de menus
app.run()
