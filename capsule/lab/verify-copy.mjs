import puppeteer from 'puppeteer-core';
const b=await puppeteer.launch({executablePath:'/tmp/chromium',headless:'shell',
 args:['--no-sandbox','--disable-gpu','--disable-dev-shm-usage']});
const p=await b.newPage();
await p.setViewport({width:1320,height:900,deviceScaleFactor:1});
await p.goto('http://127.0.0.1:8001/capsule/lab/ab.html',{waitUntil:'networkidle0'});

const truth=await p.evaluate(()=>{
  const o={};
  for (const k of ['a','b']) {
    const cap=document.querySelector(`.cap.${k}`);
    const cr=cap.getBoundingClientRect();
    const cells=[...cap.querySelectorAll('.cell')];
    const r0=cells[0].getBoundingClientRect();
    const rl=cells[cells.length-1].getBoundingClientRect();
    const sensor=cap.querySelector('.sensor').getBoundingClientRect();
    const liq=cells[cells.length-1].querySelector('.liq');
    const lr=liq?liq.getBoundingClientRect():null;
    o[k]={
      cap:[Math.round(cr.width),Math.round(cr.height)],
      cell:[+(r0.width).toFixed(1),Math.round(r0.height)],
      pitch:+(rl.left-r0.left)/(cells.length-1),
      n:cells.length,
      frac:+(r0.width/r0.height).toFixed(2),
      railH:Math.round(r0.height),
      meniscusPx: lr?+(lr.top-rl.top).toFixed(2):null,
      topClear:+(r0.top-cr.top).toFixed(1),
    };
  }
  return o;
});
console.log('MEASURED', JSON.stringify(truth,null,1));

// now check the copy against it
const copy=await p.evaluate(()=>[...document.querySelectorAll('.col .sub, .card p, .card h3')].map(e=>e.textContent.replace(/\s+/g,' ').trim()));
const problems=[];
const expect={
  a:{cellW:'10.5', cellH:'14', pitch:'13.5', rail:'14', n:'four'},
  b:{cellW:'13', cellH:'17', pitch:'16.4', rail:'17', n:'four'},
};
for (const k of ['a','b']) {
  const t=truth[k], e=expect[k];
  if (Math.abs(t.cell[0]-parseFloat(e.cellW))>0.05) problems.push(`${k}: width ${t.cell[0]} != copy ${e.cellW}`);
  if (t.cell[1]!==parseFloat(e.cellH)) problems.push(`${k}: height ${t.cell[1]} != copy ${e.cellH}`);
  if (Math.abs(t.pitch-parseFloat(e.pitch))>0.15) problems.push(`${k}: pitch ${t.pitch.toFixed(2)} != copy ${e.pitch}`);
  if (t.railH!==parseFloat(e.rail)) problems.push(`${k}: rail ${t.railH} != copy ${e.rail}`);
}
console.log(problems.length?'COPY MISMATCH:\n  '+problems.join('\n  '):'copy matches the render');
await b.close();
