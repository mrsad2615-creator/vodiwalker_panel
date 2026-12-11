import puppeteer from 'puppeteer-core';
const b=await puppeteer.launch({executablePath:'/tmp/chromium',headless:'shell',
 args:['--no-sandbox','--disable-gpu','--disable-dev-shm-usage','--hide-scrollbars']});
const p=await b.newPage();
await p.setViewport({width:1240,height:2400,deviceScaleFactor:1});
await p.goto('http://127.0.0.1:8002/capsule/lab/official.html',{waitUntil:'networkidle0'});

const audit=await p.evaluate(()=>{
  const out={problems:[], stats:{}};
  // 1. no colour anywhere: check every computed colour for saturation
  const els=[...document.querySelectorAll('.cap, .cap *')];
  const saturated=[];
  for (const el of els) {
    const cs=getComputedStyle(el);
    for (const prop of ['backgroundColor','color','borderTopColor','boxShadow','backgroundImage']) {
      const v=cs[prop]; if(!v||v==='none') continue;
      const hexes=v.match(/#([0-9a-fA-F]{6})/g)||[];
      const rgbs=v.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)/g)||[];
      for (const h of hexes) {
        const r=parseInt(h.slice(1,3),16),g=parseInt(h.slice(3,5),16),bl=parseInt(h.slice(5,7),16);
        const mx=Math.max(r,g,bl),mn=Math.min(r,g,bl);
        if (mx>30 && (mx-mn)/mx>0.30) saturated.push({el:el.className||el.tagName,prop,h});
      }
      for (const s of rgbs) {
        const [r,g,bl]=s.match(/\d+/g).map(Number);
        const mx=Math.max(r,g,bl),mn=Math.min(r,g,bl);
        if (mx>30 && (mx-mn)/mx>0.30) saturated.push({el:el.className||el.tagName,prop,v:s});
      }
    }
  }
  out.stats.saturatedHits=saturated.length;
  out.stats.saturatedSample=saturated.slice(0,6);

  // 2. nothing under the camera, nothing outside the shell
  let over=0, outside=0;
  document.querySelectorAll('.cap').forEach(cap=>{
    const cr=cap.getBoundingClientRect();
    const s=cap.querySelector('.sensor').getBoundingClientRect();
    cap.querySelectorAll('.value,.label,.kicker,.badge,.rail,.fader,.dial,.dot,.cover').forEach(el=>{
      const r=el.getBoundingClientRect();
      if(r.width<0.5||r.height<0.5) return;
      if(r.right>s.left && r.left<s.right && r.bottom>s.top && r.top<s.bottom) {over++; out.problems.push(`${cap.className} ${el.className} under sensor`);}
      if(r.left<cr.left-0.5||r.right>cr.right+0.5||r.top<cr.top-0.5||r.bottom>cr.bottom+0.5){outside++; out.problems.push(`${cap.className} ${el.className} out of shell`);}
    });
  });
  out.stats.underSensor=over; out.stats.outsideShell=outside;

  // 3. zero-size visible content
  let zero=0;
  document.querySelectorAll('.cap .value,.cap .label,.cap .badge').forEach(el=>{
    if(el.textContent.trim() && el.getBoundingClientRect().width<1){zero++; out.problems.push(`${el.className} is zero-width`);}
  });
  out.stats.zeroWidth=zero;
  return out;
});
console.log(JSON.stringify(audit.stats,null,1));
console.log('problems:', audit.problems.length?audit.problems.slice(0,8):'none');
await b.close();
