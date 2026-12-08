const fs=require('fs');const OUT=process.argv[2];
const B='#1f77b4',R='#d62728',G='#7f7f7f',LG='#c7c7c7',FONT="'Noto Sans KR','Malgun Gothic','Apple SD Gothic Neo',Arial,sans-serif";
const esc=t=>String(t).replace(/[&<>"]/g,m=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'})[m]);
function axes(ox,W,H,m,xr,yr,xt,yt,xl,yl,o={}){const pw=W-m.l-m.r,ph=H-m.t-m.b;
 const sx=x=>ox+m.l+(x-xr[0])/(xr[1]-xr[0])*pw,sy=y=>m.t+ph-(y-yr[0])/(yr[1]-yr[0])*ph;
 let s=`<rect x="${ox+m.l}" y="${m.t}" width="${pw}" height="${ph}" fill="#fff" stroke="#000" stroke-width=".8"/>`;
 xt.forEach(t=>{const x=sx(o.lx?Math.log10(t):t);s+=`<line x1="${x}" y1="${m.t+ph}" x2="${x}" y2="${m.t+ph+4}" stroke="#000" stroke-width=".8"/><text x="${x}" y="${m.t+ph+16}" text-anchor="middle" font-size="10.5">${o.xf?o.xf(t):t}</text>`});
 yt.forEach(t=>{const y=sy(t);s+=`<line x1="${ox+m.l-4}" y1="${y}" x2="${ox+m.l}" y2="${y}" stroke="#000" stroke-width=".8"/><text x="${ox+m.l-7}" y="${y+3.5}" text-anchor="end" font-size="10.5">${o.yf?o.yf(t):t}</text>`});
 if(xl)s+=`<text x="${ox+m.l+pw/2}" y="${H-22}" text-anchor="middle" font-size="11.5">${xl}</text>`;
 if(yl)s+=`<text transform="translate(${ox+12},${m.t+ph/2}) rotate(-90)" text-anchor="middle" font-size="11.5">${yl}</text>`;
 return {s,sx,sy,pw,ph};}
const xm=(x,y,r,c,w)=>`<path d="M${x-r},${y-r}L${x+r},${y+r}M${x-r},${y+r}L${x+r},${y-r}" stroke="${c}" stroke-width="${w}"/>`;
const star=(x,y,r)=>{let p='';for(let i=0;i<10;i++){const a=-Math.PI/2+i*Math.PI/5,rr=i%2?r*.42:r;p+=(i?'L':'M')+(x+Math.cos(a)*rr).toFixed(1)+','+(y+Math.sin(a)*rr).toFixed(1)}return `<path d="${p}Z" fill="#000"/>`};
const NB=[{x:.05,y:-.04,r:1},{x:-.03,y:-.06,r:0},{x:-.06,y:.03,r:1},{x:.08,y:.02,r:0},{x:.03,y:.08,r:1},{x:-.09,y:-.02,r:0},{x:.02,y:-.11,r:0},{x:-.05,y:.11,r:0},{x:.12,y:-.07,r:0},{x:-.13,y:.06,r:0},{x:.10,y:.11,r:0}];
NB.forEach(p=>p.d=Math.hypot(p.x,p.y));
let sd=11;const rnd=()=>(sd=(sd*16807)%2147483647)/2147483647;
const BG=[];while(BG.length<90){const a=rnd()*6.283,d=.46+rnd()*.48;BG.push({x:Math.cos(a)*d*1.12,y:Math.sin(a)*d*.95,r:rnd()<.42?1:0,bg:1})}
const Z=2.4,srt=[...NB].sort((a,b)=>a.d-b.d),topA=srt.slice(0,8),topB=srt.filter(p=>!p.r).slice(0,8);
const H=350;
function scatter(ox,filtered,title){const A=axes(ox,360,H,{l:42,r:10,t:28,b:58},[-1.2,1.2],[-1.1,1.1],[-1,-.5,0,.5,1],[-1,-.5,0,.5,1],'투영 축 1','투영 축 2',{xf:v=>v.toFixed(1),yf:v=>v.toFixed(1)});
 const P=p=>{const z=p.bg?1:Z;return[A.sx(p.x*z),A.sy(p.y*z)]};const top=filtered?topB:topA;let s=A.s;
 s+=`<text x="${ox+42+A.pw/2}" y="18" text-anchor="middle" font-size="12.5" font-weight="700">${title}</text>`;
 const R8=top[7].d*Z*(A.pw/2.4)+6;s+=`<circle cx="${A.sx(0)}" cy="${A.sy(0)}" r="${R8}" fill="none" stroke="#000" stroke-width=".8" stroke-dasharray="3 3"/>`;
 [...BG,...NB].forEach(p=>{const[x,y]=P(p),sel=top.includes(p);if(p.r){s+=filtered?xm(x,y,2.6,LG,1):xm(x,y,sel?4.2:2.8,R,sel?1.8:1.1)}else s+=`<circle cx="${x}" cy="${y}" r="${sel?3.8:2.6}" fill="${B}" fill-opacity="${sel?1:.45}" stroke="${sel?'#000':'none'}" stroke-width=".6"/>`;
  if(sel){const i=top.indexOf(p)+1,dx=p.x>=0?6:-6;s+=`<text x="${x+dx}" y="${y-5}" text-anchor="${p.x>=0?'start':'end'}" font-size="9.5" fill="${p.r?R:'#000'}">${i}</text>`}});
 s+=star(A.sx(0),A.sy(0),6);const lx=ox+258,ly=34,lh=48;s+=`<rect x="${lx}" y="${ly}" width="88" height="${lh}" fill="#fff" stroke="#bbb" stroke-width=".6"/><circle cx="${lx+10}" cy="${ly+11}" r="3.2" fill="${B}"/><text x="${lx+19}" y="${ly+14.5}" font-size="10">허용 청크</text>`;
 s+=filtered?xm(lx+10,ly+25,3,LG,1.1)+`<text x="${lx+19}" y="${ly+28.5}" font-size="10">후보 아님</text>`:xm(lx+10,ly+25,3,R,1.4)+`<text x="${lx+19}" y="${ly+28.5}" font-size="10">권한 밖</text>`;
 s+=star(lx+10,ly+39,4.5)+`<text x="${lx+19}" y="${ly+42.5}" font-size="10">질의</text>`;return s;}
function kd(ox){const A=axes(ox,360,H,{l:46,r:10,t:28,b:58},[.5,8.5],[.1,.32],[1,2,3,4,5,6,7,8],[.1,.15,.2,.25,.3],'k (이웃 순위)','코사인 거리',{yf:v=>v.toFixed(2)});
 let s=A.s+`<text x="${ox+46+A.pw/2}" y="18" text-anchor="middle" font-size="12.5" font-weight="700">(c) k번째 이웃까지 거리</text>`;
 const line=(arr,c,dash,mk)=>{const pts=arr.map((p,i)=>[A.sx(i+1),A.sy(p.d*2)]);s+=`<polyline points="${pts.map(p=>p.join(',')).join(' ')}" fill="none" stroke="${c}" stroke-width="1.4" ${dash?'stroke-dasharray="4 3"':''}/>`;pts.forEach(([x,y],i)=>{s+=mk==='x'?xm(x,y,3.2,c,1.4):`<circle cx="${x}" cy="${y}" r="3" fill="${c}"/>`;if(mk==='x'&&arr[i].r)s+=`<circle cx="${x}" cy="${y}" r="6.5" fill="none" stroke="${c}" stroke-width=".8"/>`})};
 line(topA,R,true,'x');line(topB,B,false,'o');
 s+=`<rect x="${ox+56}" y="36" width="160" height="46" fill="#fff" stroke="#bbb" stroke-width=".6"/><line x1="${ox+64}" y1="49" x2="${ox+86}" y2="49" stroke="${R}" stroke-dasharray="4 3" stroke-width="1.4"/>${xm(ox+75,49,3,R,1.4)}<text x="${ox+92}" y="52.5" font-size="10">필터 없음 (○ = 권한 밖)</text><line x1="${ox+64}" y1="69" x2="${ox+86}" y2="69" stroke="${B}" stroke-width="1.4"/><circle cx="${ox+75}" cy="69" r="3" fill="${B}"/><text x="${ox+92}" y="72.5" font-size="10">사전 필터</text>`;
 const y1=A.sy(topA[7].d*2),y2=A.sy(topB[7].d*2),x8=A.sx(8);s+=`<line x1="${x8-14}" y1="${y1}" x2="${x8-14}" y2="${y2+4}" stroke="#000" stroke-width=".7" marker-end="url(#ah)"/><text x="${x8-4}" y="${y1+18}" text-anchor="end" font-size="9.5">반경 ${(topA[7].d*2).toFixed(3)} → ${(topB[7].d*2).toFixed(3)}</text>`;return s;}
const W=1100;
let svg=`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${W} ${H}" width="${W}" height="${H}" font-family="${FONT}"><defs><marker id="ah" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="6" markerHeight="6" orient="auto"><path d="M0,0L10,5L0,10z"/></marker></defs><rect width="100%" height="100%" fill="#fff"/>`;
svg+=scatter(0,false,'(a) 필터 없음 (평가용 대조 실험)')+scatter(368,true,'(b) EKL 사전 필터 (운영 경로)')+kd(736);
svg+=`<text x="${W/2}" y="${H-6}" text-anchor="middle" font-size="10" fill="#555">청크 임베딩의 2차원 투영(질의 주변 2.4배 확대) · 점선 원 = 8번째 이웃까지 거리 · 설명용 예시 데이터</text></svg>`;
fs.writeFileSync(OUT+'/acl-prefilter-neighbors.svg',svg);
/* funnel */
{const F=[['전체 색인 청크',12480,1],['게시·활성 색인',9870,1],['SearchFilter 통과',3960,0],['키워드+벡터',40,0],['RRF 상위',20,0],['재정렬 상위 k',5,0],['재검사 통과',5,0],['인용',3,0]];
 const W2=560,H2=300,m={l:100,r:50,t:28,b:48},A=axes(0,W2,H2,m,[0,5],[0,F.length],[1,10,100,1000,10000,100000],[],'청크 수(로그 눈금)','',{lx:1,xf:t=>t>=1000?(t/1000)+'k':t});
 let s=`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${W2} ${H2}" width="${W2}" height="${H2}" font-family="${FONT}"><rect width="100%" height="100%" fill="#fff"/>`+A.s+`<text x="${m.l+A.pw/2}" y="18" text-anchor="middle" font-size="12.5" font-weight="700">단계별 남은 청크 수</text>`;const bh=A.ph/F.length;
 [1,10,100,1000,10000].forEach(t=>{const x=A.sx(Math.log10(t));s+=`<line x1="${x}" y1="${m.t}" x2="${x}" y2="${m.t+A.ph}" stroke="#e5e5e5" stroke-width=".6"/>`});
 F.forEach(([n,v,g],i)=>{const y=m.t+i*bh+bh*.2,w=A.sx(Math.log10(v))-m.l;s+=`<rect x="${m.l}" y="${y}" width="${Math.max(1.5,w)}" height="${bh*.6}" fill="${g?'#bdbdbd':B}"/><text x="${m.l-6}" y="${y+bh*.3+3.5}" text-anchor="end" font-size="10.5">${n}</text><text x="${m.l+w+4}" y="${y+bh*.3+3.5}" font-size="10">${v.toLocaleString('en-US')}</text>`});
 s+=`<rect x="${m.l}" y="${m.t}" width="${A.pw}" height="${A.ph}" fill="none" stroke="#000" stroke-width=".8"/><text x="${W2/2}" y="${H2-4}" text-anchor="middle" font-size="10" fill="#555">회색 = 게시·색인 상태 필터, 파랑 = SearchFilter(ACL OID 집합) 적용 이후 · 예시 값</text></svg>`;
 fs.writeFileSync(OUT+'/acl-prefilter-funnel.svg',s);}
