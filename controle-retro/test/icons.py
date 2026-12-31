from playwright.sync_api import sync_playwright
ic='''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="100%%" height="100%%"><rect width="512" height="512" fill="#c4240f"/><g transform="rotate(18 256 256)"><rect x="176" y="60" width="176" height="430" rx="26" fill="#6e1206"/><rect x="164" y="44" width="176" height="430" rx="26" fill="#211f1d"/><rect x="164" y="44" width="20" height="430" rx="10" fill="#45423d"/><rect x="186" y="66" width="132" height="58" rx="8" fill="#4a0f0a"/><circle cx="210" cy="95" r="10" fill="#ff5a3c"/><circle cx="252" cy="214" r="58" fill="#45423d"/><circle cx="252" cy="214" r="27" fill="#e6decc"/>%s</g></svg>'''%''.join(f'<rect x="{188+c*46}" y="{302+r*40}" width="36" height="26" rx="6" fill="{["#5a564f"]*3 and ("#5a564f" if r<2 else ["#e8452e","#2f8f4e","#e0b21c"][c])}"/>' for r in range(3) for c in range(3))
with sync_playwright() as p:
    b=p.chromium.launch();g=b.new_page()
    def s(w,h,html,*o):
        g.set_viewport_size(dict(width=w,height=h));g.set_content('<body style="margin:0;overflow:hidden">'+html);
        for f in o:g.screenshot(path=f)
    s(192,192,f'<div style="width:192px;height:192px">{ic}</div>','assets/icon.png','res/drawable-nodpi/icon.png')
    s(320,180,f'<div style="width:320px;height:180px;background:#c4240f;display:flex;align-items:center;font:italic 800 34px/1.05 Helvetica,Arial;color:#f5eee0"><div style="width:150px;height:150px;flex:none">{ic}</div><div>Controle<br>Retro</div></div>','res/drawable-nodpi/banner.png')
