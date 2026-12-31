from playwright.sync_api import sync_playwright
import time,cv2,numpy as np,dns.message
q=np.array([[int(c) for c in l.strip()] for l in open('/tmp/qr.txt')],np.uint8);im=np.kron(np.pad(1-q,4,constant_values=1)*255,np.ones((8,8),np.uint8)).astype(np.uint8)
print('QR',cv2.QRCodeDetector().detectAndDecode(im)[0]);print(dns.message.from_wire(open('/tmp/mdns.bin','rb').read()))
U='http://127.0.0.1:8070/r/abcdefgh/'
with sync_playwright() as p:
    b=p.chromium.launch();c=b.new_context(viewport=dict(width=390,height=844),device_scale_factor=2,has_touch=True);g=c.new_page()
    g.on('pageerror',lambda e:print('ERR',e))
    print('sem chave',g.request.get('http://127.0.0.1:8070/').status)
    g.goto(U);g.wait_for_timeout(800);g.screenshot(path='/tmp/pair.png')
    g.click('#pGo');g.wait_for_selector('#pin',state='visible');g.fill('#pin','000000');g.click('#pGo');g.wait_for_timeout(500);print('errado:',g.inner_text('#pErr'))
    g.fill('#pin',open('/tmp/fake/code').read());g.click('#pGo');g.wait_for_timeout(3500);print('estado',g.inner_text('#say'),g.request.get(U+'state').text())
    for k in ['HOME','OK','7','PLAY','VOLUP']:g.click(f'main [data-k="{k}"]')
    g.wait_for_timeout(700);print('vol',g.inner_text('#say'));g.screenshot(path='/tmp/main.png')
    bx=g.locator('#ok').bounding_box();g.mouse.move(bx['x']+30,bx['y']+30);g.mouse.down();g.wait_for_timeout(700);g.mouse.up()
    bx=g.locator('[data-k=RIGHT]').bounding_box();g.mouse.move(bx['x']+bx['width']-15,bx['y']+bx['height']/2);g.mouse.down();g.wait_for_timeout(900);g.mouse.up()
    g.click('#fav button >> nth=0');g.click('#kb');g.fill('#txt','olá ação');g.click('#tGo');g.wait_for_timeout(400);g.screenshot(path='/tmp/text.png')
    g.click('#dText [data-x]');g.click('#fav button >> nth=4');g.wait_for_timeout(300)
    g.reload();g.wait_for_timeout(800);print('reabrir',g.inner_text('#say'))
    for w,h in((375,667),(360,740),(700,800)):
        g.set_viewport_size(dict(width=w,height=h));g.wait_for_timeout(200);print(w,h,g.evaluate("[document.documentElement.scrollWidth,JSON.stringify(document.querySelector('main').getBoundingClientRect()),document.querySelector('main').scrollHeight-document.querySelector('main').clientHeight]"));g.screenshot(path=f'/tmp/s{w}.png')
