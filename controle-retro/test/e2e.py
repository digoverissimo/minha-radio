from playwright.sync_api import sync_playwright
import subprocess,time
U='http://127.0.0.1:8070/r/abcdefgh/'
with sync_playwright() as p:
    g=p.chromium.launch().new_context(viewport=dict(width=390,height=844),device_scale_factor=2,has_touch=True).new_page()
    g.on('pageerror',lambda e:print('ERR',e))
    g.goto(U);g.wait_for_timeout(900);print('1',g.inner_text('#pTit'));g.screenshot(path='/tmp/help.png')
    subprocess.Popen(['python3','test/fake_tv.py']);g.wait_for_timeout(5000);print('2',g.inner_text('#pTit'))
    g.wait_for_timeout(5000);print('3 aberto?',g.evaluate("document.querySelector('#dPair').open"),g.inner_text('#say'))
    for k in ['HOME','OK','7','VOLUP','POWER']:g.click(f'main [data-k="{k}"]')
    b=g.locator('#ok').bounding_box();g.mouse.move(b['x']+30,b['y']+30);g.mouse.down();g.wait_for_timeout(700);g.mouse.up()
    b=g.locator('[data-k=RIGHT]').bounding_box();g.mouse.move(b['x']+b['width']-15,b['y']+b['height']/2);g.mouse.down();g.wait_for_timeout(900);g.mouse.up()
    g.click('#fav button >> nth=0');g.click('#kb');g.fill('#txt','olá ação');g.click('#tGo');g.wait_for_timeout(500);print('4',g.inner_text('#say'),g.request.get(U+'state').text())
    print('app desconhecida',g.request.post(U+'app',data='x;reboot').status)
