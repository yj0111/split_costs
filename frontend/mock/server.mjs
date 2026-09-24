// 개발용 목 API — Kotlin 서버 없이 프론트만 돌려볼 때 (node mock/server.mjs). 정산 로직은 백엔드와 같은 규칙.
import http from 'node:http'
const rid=()=>Math.random().toString(36).slice(2,10)
const groups=new Map(); const tokens=new Map(); const tickets=new Map()
const dec=c=>['KRW','JPY','VND','THB','TWD'].includes(c)?0:2
const rnd=(v,c)=>{const m=10**dec(c);return Math.round(v*m)/m}
function compute(g,mode='MIN'){
  const cur=g.currency,paid={},owed={};g.members.forEach(m=>{paid[m.id]=0;owed[m.id]=0});let total=0,fundIn=0
  for(const e of g.expenses){const base=e.amount*e.rate
    if(e.kind==='DEPOSIT'){e.payers.forEach(p=>{paid[p.memberId]+=p.amount*e.rate;fundIn+=p.amount*e.rate});continue}
    if(e.kind==='EXPENSE')total+=base
    e.payers.forEach(p=>{if(paid[p.memberId]!=null)paid[p.memberId]+=p.amount*e.rate})
    const parts=e.participants.filter(id=>owed[id]!=null);if(!parts.length)continue
    let sh={};if(e.splitType==='EXACT')parts.forEach(id=>sh[id]=(+e.shares[id]||0)*e.rate)
    else if(e.splitType==='RATIO'){const s=parts.reduce((a,id)=>a+(+e.shares[id]||0),0)||parts.length;parts.forEach(id=>sh[id]=base*(+e.shares[id]||0)/s)}
    else parts.forEach(id=>sh[id]=base/parts.length)
    let acc=0;parts.forEach((id,i)=>{let v=rnd(sh[id],cur);if(i===parts.length-1)v=rnd(base-acc,cur);acc+=v;owed[id]+=v})}
  const net={};g.members.forEach(m=>net[m.id]=rnd(paid[m.id]-owed[m.id],cur))
  if(g.fundEnabled&&g.treasurerId&&net[g.treasurerId]!=null&&fundIn)net[g.treasurerId]=rnd(net[g.treasurerId]-fundIn,cur)
  g.settlements.forEach(s=>{if(net[s.fromMemberId]!=null)net[s.fromMemberId]=rnd(net[s.fromMemberId]+s.amount,cur);if(net[s.toMemberId]!=null)net[s.toMemberId]=rnd(net[s.toMemberId]-s.amount,cur)})
  const eps=dec(cur)?0.005:0.5;let transfers=[]
  if(mode==='MIN'){const deb=Object.entries(net).filter(([,v])=>v<-eps).map(([id,v])=>({id,v:-v})).sort((a,b)=>b.v-a.v);const cre=Object.entries(net).filter(([,v])=>v>eps).map(([id,v])=>({id,v})).sort((a,b)=>b.v-a.v);let i=0,j=0
    while(i<deb.length&&j<cre.length){const a=Math.min(deb[i].v,cre[j].v);transfers.push({fromMemberId:deb[i].id,toMemberId:cre[j].id,amount:rnd(a,cur)});deb[i].v-=a;cre[j].v-=a;if(deb[i].v<=eps)i++;if(cre[j].v<=eps)j++}}
  else{// 백엔드와 같은 규칙: 마지막 채무자 전까지는 비율+잔차는 최대 채권자, 마지막 채무자는 남은 만큼
    const cre=Object.entries(net).filter(([,v])=>v>eps).sort((a,b)=>a[1]-b[1]);const sum=cre.reduce((a,[,v])=>a+v,0);const left=Object.fromEntries(cre);const deb=Object.entries(net).filter(([,v])=>v<-eps)
    if(sum)deb.forEach(([d,v],di)=>{if(di===deb.length-1){cre.forEach(([c])=>{const a=rnd(left[c],cur);if(a>eps)transfers.push({fromMemberId:d,toMemberId:c,amount:a})});return}
      const debt=rnd(-v,cur);let acc=0;cre.forEach(([c,cv],i)=>{const a=i===cre.length-1?rnd(debt-acc,cur):rnd(debt*cv/sum,cur);acc+=a;left[c]-=a;if(a>eps)transfers.push({fromMemberId:d,toMemberId:c,amount:a})})})}
  return {currency:cur,total:rnd(total,cur),perPerson:g.members.length?rnd(total/g.members.length,cur):0,fundIn,paid,owed,net,transfers,mode}
}
const detail=(g,uid,mode)=>({...g,role:g.owner===uid?'OWNER':'MEMBER',inviteUrl:`http://localhost:5173/join/${g.inviteCode}`,version:1,members:g.members.map(m=>({id:m.id,name:m.name,linked:!!m.userId,isMe:m.userId===uid})),summary:compute(g,mode)})
const send=(res,code,body)=>{res.writeHead(code,{'Content-Type':'application/json','Access-Control-Allow-Origin':'*','Access-Control-Allow-Headers':'*','Access-Control-Allow-Methods':'*'});res.end(body===undefined?'':JSON.stringify(body))}
const err=(res,code,message)=>send(res,code,{code:'error',message})
http.createServer(async(req,res)=>{
  if(req.method==='OPTIONS')return send(res,204)
  const url=new URL(req.url,'http://x');const p=url.pathname.split('/').filter(Boolean);let body='';for await(const c of req)body+=c;const b=body?JSON.parse(body):{}
  const auth=req.headers.authorization?.replace('Bearer ','');const tk=p[3]==='events'&&!p[4]?tickets.get(url.searchParams.get('token')):null;const uid=auth?tokens.get(auth):(tk&&tk.gid===p[2]&&tk.exp>Date.now()?tk.uid:null)
  if(p[1]==='auth'){const t=b.existingToken&&tokens.has(b.existingToken)?b.existingToken:rid();if(!tokens.has(t))tokens.set(t,rid());return send(res,200,{token:t,userId:tokens.get(t)})}
  if(p[1]==='invites'){const g=[...groups.values()].find(x=>x.inviteCode===p[2]);if(!g)return err(res,404,'초대 링크가 유효하지 않아요')
    if(p[3]==='join'){if(!uid)return err(res,401,'인증이 필요해요');if(!g.memberships.includes(uid)){if(b.memberId){const m=g.members.find(m=>m.id===b.memberId);if(m.userId&&m.userId!==uid)return err(res,400,'이미 다른 사람이 이어받은 이름이에요');m.userId=uid}else if(b.name)g.members.push({id:rid(),name:b.name});else return err(res,400,'이름을 고르세요');g.memberships.push(uid)}return send(res,200,detail(g,uid,'MIN'))}
    return send(res,200,{groupId:g.id,name:g.name,memberCount:g.members.length,members:g.members.map(m=>({id:m.id,name:m.name,linked:!!m.userId,isMe:m.userId===uid}))})}
  if(!uid)return err(res,401,'인증이 필요해요')
  if(p[1]==='groups'){
    if(!p[2]){if(req.method==='GET')return send(res,200,[...groups.values()].filter(g=>g.memberships.includes(uid)).map(g=>({id:g.id,name:g.name,currency:g.currency,startDate:g.startDate,endDate:g.endDate,memberCount:g.members.length,expenseCount:g.expenses.length,total:compute(g).total,role:g.owner===uid?'OWNER':'MEMBER'})))
      const g={id:rid(),name:b.name,currency:b.currency||'KRW',startDate:b.startDate||null,endDate:b.endDate||null,fundEnabled:false,treasurerId:null,archived:false,inviteCode:rid(),owner:uid,memberships:[uid],members:(b.memberNames||[]).map(n=>({id:rid(),name:n})),expenses:[],settlements:[]};groups.set(g.id,g);return send(res,201,detail(g,uid,'MIN'))}
    const g=groups.get(p[2]);if(!g)return err(res,404,'그룹을 찾을 수 없어요');if(!g.memberships.includes(uid))return err(res,403,'권한이 없어요')
    if(!p[3]){if(req.method==='GET')return send(res,200,detail(g,uid,url.searchParams.get('mode')||'MIN'));if(req.method==='PATCH'){if(b.fundEnabled===false&&g.expenses.some(e=>e.kind==='DEPOSIT'))return err(res,400,'회비 기록이 있어서 끌 수 없어요');Object.assign(g,Object.fromEntries(Object.entries(b).filter(([,v])=>v!==undefined)));if(b.fundEnabled===false)g.treasurerId=null;return send(res,200,detail(g,uid,'MIN'))}if(req.method==='DELETE'){groups.delete(g.id);return send(res,204)}}
    if(p[3]==='events'&&p[4]==='ticket'){const t=rid()+rid();tickets.set(t,{uid,gid:g.id,exp:Date.now()+60000});return send(res,200,{ticket:t,expiresInSeconds:60})}
    if(p[3]==='events'){res.writeHead(200,{'Content-Type':'text/event-stream','Access-Control-Allow-Origin':'*'});res.write('event: connected\ndata: ok\n\n');return}
    if(p[3]==='invite'){if(g.owner!==uid)return err(res,403,'그룹을 만든 사람만 할 수 있어요');g.inviteCode=rid();return send(res,200,detail(g,uid,'MIN'))}
    if(p[3]==='members'){if(req.method==='POST'){const m={id:rid(),name:b.name};g.members.push(m);return send(res,201,{id:m.id,name:m.name,linked:false,isMe:false})}const m=g.members.find(x=>x.id===p[4]);if(!m)return err(res,404,'멤버 없음');if(req.method==='PATCH'){m.name=b.name;return send(res,200,{id:m.id,name:m.name,linked:false,isMe:false})}if(g.treasurerId===m.id)return err(res,400,'총무는 먼저 다른 사람으로 바꿔주세요');if(g.expenses.some(e=>e.participants.includes(m.id)||e.payers.some(p=>p.memberId===m.id)))return err(res,400,'지출에 포함된 멤버는 삭제할 수 없어요');if(m.userId){if(m.userId===g.owner)return err(res,400,'그룹을 만든 사람은 삭제할 수 없어요');g.memberships=g.memberships.filter(u=>u!==m.userId)}g.members=g.members.filter(x=>x!==m);return send(res,204)}
    if(p[3]==='expenses'){const items=p[4]==='bulk'?b.items:(req.method==='DELETE'?[]:[b]);if(items.some(r=>r.kind==='DEPOSIT')&&!g.treasurerId)return err(res,400,'총무를 먼저 정해주세요')
      const mk=r=>({id:rid(),version:1,...r,title:r.title||(r.kind==='DEPOSIT'?'회비 입금':r.kind==='LOAN'?'빌려준 돈':r.category),rate:r.rate||1,currency:r.currency||g.currency,shares:r.shares||{}})
      if(p[4]==='bulk'){const c=b.items.map(mk);g.expenses.push(...c);return send(res,201,c)}
      if(req.method==='POST'){const e=mk(b);g.expenses.push(e);return send(res,201,e)}
      const i=g.expenses.findIndex(x=>x.id===p[4]);if(i<0)return err(res,404,'지출 없음');if(req.method==='PUT'){const cur=g.expenses[i];if(b.version!=null&&b.version!==cur.version)return send(res,409,{code:'conflict',message:'다른 사람이 먼저 수정했어요. 새로 불러온 내용을 확인하고 다시 저장해주세요'});g.expenses[i]={...mk(b),id:p[4],version:cur.version+1};return send(res,200,g.expenses[i])}g.expenses.splice(i,1);return send(res,204)}
    if(p[3]==='settlements'){if(req.method==='POST'){const s={id:rid(),...b,date:b.date||new Date().toISOString().slice(0,10)};g.settlements.push(s);return send(res,201,s)}g.settlements=g.settlements.filter(s=>s.id!==p[4]);return send(res,204)}
  }
  err(res,404,'not found')
}).listen(8080,()=>console.log('mock api on :8080'))
