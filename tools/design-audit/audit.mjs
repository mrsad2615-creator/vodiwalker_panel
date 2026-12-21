import { chromium } from 'playwright';
import axe from 'axe-core';
import { mkdir, writeFile } from 'node:fs/promises';
import path from 'node:path';

const base = process.env.DYNOVA_AUDIT_URL || 'http://127.0.0.1:8000';
const out = process.env.DYNOVA_AUDIT_OUT || 'qa-output/design';
const scenes = ['MUSIC','INCOMING_CALL','TIMER','CHARGING','FLASHLIGHT','VOLUME_HUD','FOCUS_DND','RINGER_SILENT','NOTIFICATION','HEADPHONES'];
const routes=['ACTIVITY_LIBRARY','ACTIVITIES','SETTINGS','APPEARANCE','MUSIC','NOTIFICATIONS','TITANIUM','LEGACY_ADDITIONS','PROFILES','CUSTOMIZATION','PERMISSIONS','DIAGNOSTICS'];
const cases = [];
await mkdir(out,{recursive:true});
const browser = await chromium.launch();
try {
  for (const width of [360, 430, 900]) {
    const page = await browser.newPage({viewport:{width,height:900},reducedMotion:'reduce'});
    const errors = [];
    page.on('pageerror',error=>errors.push(error.message));
    try {
      await page.goto(base,{waitUntil:'domcontentloaded'});
      await page.waitForFunction(()=>!!window.__dynovaStore && !!document.querySelector('.dynova-home'));
      await page.addScriptTag({content:axe.source});
      const check = async (name, selector) => {
        const target=page.locator(selector).last();
        const visible=await target.isVisible();
        const bounds=visible?await target.evaluate(el=>{
          const rect=el.getBoundingClientRect();
          return {width:rect.width,inViewport:rect.left>=-2&&rect.right<=innerWidth+2,overflow:el.scrollWidth>el.clientWidth+2};
        }):null;
        const violations=visible?await target.evaluate(async el=>(await window.axe.run(el,{runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21a','wcag21aa']}})).violations.map(v=>({id:v.id,impact:v.impact,nodes:v.nodes.length}))):[];
        const item={width,name,visible,bounds,violations,errors:errors.slice()};
        cases.push(item);
        if(visible&&width===430){
          await mkdir(path.join(out,'aesthetic-input'),{recursive:true});
          await target.screenshot({path:path.join(out,'aesthetic-input',`${name}.png`),animations:'disabled',timeout:5000});
        }
        if(visible)await page.screenshot({path:path.join(out,`${width}-${name}.png`),animations:'disabled'});
      };
      await check('home','.dynova-home');
      if(width===430){
        for(const screen of routes){
          await page.evaluate(screen=>window.__dynovaStore.dispatch({type:'NAVIGATE',screen}),screen);
          await page.waitForFunction(screen=>window.__dynovaStore.screen===screen,screen);
          const target=page.locator(screen==='ACTIVITY_LIBRARY'?'.activity-library':`[data-studio-screen="${screen}"]`).last();
          await target.waitFor({state:'visible'});
          await target.screenshot({path:path.join(out,'aesthetic-input',`page-${screen.toLowerCase()}.png`),animations:'disabled',timeout:5000});
        }
        await page.evaluate(()=>window.__dynovaStore.dispatch({type:'NAVIGATE',screen:'DASHBOARD'}));
      }

      for (const titanium of [false,true]) {
        await page.evaluate(value=>window.__dynovaStore.dispatch({type:'SET_TITANIUM',key:'enabled',value}),titanium);
        for(const scenario of scenes){
          await page.evaluate(scenario=>window.__dynovaStore.dispatch({type:'RUN_SCENARIO',scenario,size:'LARGE'}),scenario);
          const selector=`[data-studio-engine="${titanium?'titanium':'standard'}"]`;
          await page.locator(selector).last().waitFor({state:'visible',timeout:2500}).catch(()=>{});
          await check(`${titanium?'ti':'standard'}-${scenario.toLowerCase()}`,selector);
        }
      }
    } catch(error){cases.push({width,name:'browser execution',fatal:error.message});}
    finally {await page.close();}
  }
} finally {await browser.close();}
const axes = item=>[!!item.visible,!!item.bounds?.inViewport&&!item.bounds?.overflow,!(item.violations||[]).length && !!item.visible,!(item.errors||[]).length&&!item.fatal];
const passed=cases.flatMap(axes).filter(Boolean).length;
const score=cases.length?Math.round(100*passed/(cases.length*4)):0;
const critical=cases.filter(item=>item.fatal||!item.visible||item.errors?.length||item.violations?.some(v=>v.impact==='critical'));
const report={score,scale:100,method:'Equal-weight checks: visible, horizontal fit, no audited WCAG violations, no JS errors. Not an aesthetic rating.',critical:critical.length,cases};
await writeFile(path.join(out,'report.json'),JSON.stringify(report,null,2));
const summary=`## DYNOVA design audit\n\n**${score}/100** across ${cases.length} browser cases. Critical gates failed: **${critical.length}**.\n\n${report.method}\n`;
await writeFile(path.join(out,'summary.md'),summary);
if(process.env.GITHUB_STEP_SUMMARY)await writeFile(process.env.GITHUB_STEP_SUMMARY,summary,{flag:'a'});
console.log(summary);
if(critical.length||score<85||cases.length!==63)process.exitCode=1;
