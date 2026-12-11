import React, { useEffect, useMemo, useState } from 'react'
import { auth, googleProvider, signInWithPopup, signOut, onAuthStateChanged } from './firebase'
import { createRoot } from 'react-dom/client'
import {
  Activity, ArrowDownRight, ArrowUpRight, BarChart3, Bell, CalendarDays,
  Check, ChevronDown, ChevronRight, CircleHelp, Clock3, Copy, Crown,
  Flame, Gauge, Globe2, Home, LogOut, Menu, MoreHorizontal, Plus,
  RefreshCw, Search, Settings2, ShieldCheck, Sparkles, Target, Timer,
  Trophy, Users, X, Zap
} from 'lucide-react'
import './style.css'

const FB = (import.meta.env.VITE_FB_URL || 'https://focuslock-416f7-default-rtdb.firebaseio.com').replace(/\/+$/, '')
const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'
const todayKey = () => {
  const d = new Date()
  return Number(`${d.getFullYear()}${String(d.getMonth()+1).padStart(2,'0')}${String(d.getDate()).padStart(2,'0')}`)
}
const dayKey = (offset=0) => {
  const d = new Date(); d.setDate(d.getDate()-offset)
  return Number(`${d.getFullYear()}${String(d.getMonth()+1).padStart(2,'0')}${String(d.getDate()).padStart(2,'0')}`)
}
const fmt = m => {
  const n = Math.max(0, Math.floor(Number(m)||0))
  return n >= 60 ? `${Math.floor(n/60)}h ${n%60}m` : `${n}m`
}
const readProfile = () => {
  try { return JSON.parse(localStorage.getItem('focuslock_profile') || '{}') } catch { return {} }
}
const saveProfile = p => localStorage.setItem('focuslock_profile', JSON.stringify(p))
const makeUid = () => {
  const old = localStorage.getItem('focuslock_uid')
  if (old) return old
  const id = crypto.randomUUID().replaceAll('-','').slice(0,20)
  localStorage.setItem('focuslock_uid', id)
  return id
}
async function db(path, method='GET', body) {
  const user = auth.currentUser
  if (!user) throw new Error('Please sign in first.')
  const token = await user.getIdToken()
  const url = new URL(`${FB}/${path.replace(/^\/+/, '')}.json`)
  url.searchParams.set('auth', token)
  const res = await fetch(url.toString(), {
    method, headers: {'Content-Type':'application/json'},
    body: body === undefined ? undefined : JSON.stringify(body)
  })
  const raw = await res.text()
  if (!res.ok) throw new Error(`Firebase ${res.status}: ${raw || res.statusText}`)
  return raw ? JSON.parse(raw) : null
}
function normalizeMembers(obj={}) {
  return Object.entries(obj || {}).map(([uid,m]) => ({
    uid, name: m?.name || 'Member', updated: Number(m?.updated)||0,
    total: Number(m?.total)||0, streak: Number(m?.streak)||0,
    days: m?.days || {}
  }))
}
function App() {
  const [profile,setProfile] = useState(readProfile)
  const [user,setUser] = useState(null)
  const [authLoading,setAuthLoading] = useState(true)
  const [authError,setAuthError] = useState('')
  const uid = user?.uid || ''
  const [group,setGroup] = useState(null)
  const [members,setMembers] = useState([])
  const [personalStats,setPersonalStats] = useState(null)
  const [page,setPage] = useState('Overview')
  const [period,setPeriod] = useState('7 days')
  const [busy,setBusy] = useState(false)
  const [notice,setNotice] = useState('')
  const [modal,setModal] = useState('')
  const [displayName,setDisplayName] = useState(profile.name || '')
  const [groupName,setGroupName] = useState('')
  const [joinCode,setJoinCode] = useState('')
  const [timerSeconds,setTimerSeconds] = useState(25*60)
  const [running,setRunning] = useState(false)
  const [remaining,setRemaining] = useState(25*60)
  const [goal,setGoal] = useState(120)
  const [search,setSearch] = useState('')

  useEffect(() => {
    return onAuthStateChanged(auth, currentUser => {
      setUser(currentUser)
      setAuthLoading(false)
      setAuthError('')
    })
  }, [])

  async function login() {
    setAuthError('')
    try {
      await signInWithPopup(auth, googleProvider)
    } catch (error) {
      setAuthError(error.message || 'Google sign-in failed.')
    }
  }

  async function refreshPersonalStats() {
    if (!uid) return
    try {
      const data = await db(`users/${uid}/stats`)
      setPersonalStats(data || {days:{},apps:{},exits:[]})
    } catch (e) {
      setNotice(`Could not load your personal statistics: ${e.message}`)
    }
  }

  const myMember = members.find(m=>m.uid===uid)
  const personalDays = personalStats?.days || {}
  const focusMsForDay = key => Number(personalDays[key]?.focusMs || 0)
  const myToday = Math.floor(focusMsForDay(todayKey()) / 60000)
  const myWeek = Array.from({length:7},(_,i)=>Math.floor(focusMsForDay(dayKey(i))/60000)).reduce((a,b)=>a+b,0)
  const myTotal = Math.floor(Object.values(personalDays).reduce((sum,d)=>sum+Number(d?.focusMs||0),0)/60000)
  const sessionsTotal = Object.values(personalDays).reduce((sum,d)=>sum+Number(d?.sessions||0),0)
  const attemptsTotal = Object.values(personalDays).reduce((sum,d)=>sum+Number(d?.attempts||0),0)
  const myStreak = Number(personalStats?.streak ?? myMember?.streak ?? 0)
  const bestStreak = Number(personalStats?.bestStreak || 0)
  const appCount = Object.keys(personalStats?.apps || {}).length
  const exitCount = Array.isArray(personalStats?.exits) ? personalStats.exits.length : 0
  const ranked = useMemo(()=>[...members].sort((a,b)=>value(b,period)-value(a,period)),[members,period])
  const rank = ranked.findIndex(m=>m.uid===uid)+1
  const weekBars = Array.from({length:7},(_,i)=>({label:new Date(Date.now()-(6-i)*86400000).toLocaleDateString('en',{weekday:'short'}), value:Math.floor(focusMsForDay(dayKey(6-i))/60000)}))
  const maxBar = Math.max(30,...weekBars.map(x=>x.value))

  function value(m,p) {
    if (p==='Today') return Number(m.days?.[todayKey()]||0)
    if (p==='7 days') return Array.from({length:7},(_,i)=>Number(m.days?.[dayKey(i)]||0)).reduce((a,b)=>a+b,0)
    return m.total
  }
  async function refresh() {
    if (!user || !profile.code) { setGroup(null); setMembers([]); return }
    try {
      const data = await db(`groups/${profile.code}`)
      if (!data) throw new Error('This group no longer exists.')
      setGroup({name:data.name || 'Study group',code:profile.code})
      setMembers(normalizeMembers(data.members))
      setNotice('')
    } catch(e) { setNotice(e.message.includes('Firebase') ? 'Could not load group data. Check Firebase rules and connection.' : e.message) }
  }
  useEffect(()=>{ if (user) refresh() },[profile.code,user])
  useEffect(()=>{
    if (!user) { setPersonalStats(null); return }
    refreshPersonalStats()
    const id=setInterval(refreshPersonalStats,30000)
    return ()=>clearInterval(id)
  },[uid])
  useEffect(()=>{
    if (!user || !profile.code) return
    const id=setInterval(refresh,20000)
    return ()=>clearInterval(id)
  },[profile.code,user])
  useEffect(()=>{
    if (!running) return
    const id=setInterval(()=>setRemaining(s=>{
      if (s<=1) { setRunning(false); setNotice('Focus session finished. Add your minutes to your profile.'); return 0 }
      return s-1
    }),1000)
    return ()=>clearInterval(id)
  },[running])
  function persistProfile(p) { setProfile(p); saveProfile(p) }
  async function createGroup(e) {
    e.preventDefault()
    const n=displayName.trim(), gn=groupName.trim()
    if(!n || !gn) return setNotice('Enter your name and a group name.')
    setBusy(true); setNotice('')
    try {
      let code=''
      for(let i=0;i<8;i++) {
        code=Array.from({length:6},()=>alphabet[Math.floor(Math.random()*alphabet.length)]).join('')
        if(!(await db(`groups/${code}/name`))) break
      }
      await db(`groups/${code}/name`,'PUT',gn.slice(0,30))
      await db(`groups/${code}/created`,'PUT',Date.now())
      await db(`groups/${code}/members/${uid}`,'PUT',{name:n.slice(0,20),updated:Date.now(),total:0,streak:0,days:{}})
      persistProfile({name:n.slice(0,20),code})
      setModal(''); setPage('Groups')
    } catch(e) { setNotice(`Couldn't create group: ${e.message}`) }
    finally { setBusy(false) }
  }
  async function joinGroup(e) {
    e.preventDefault()
    const n=displayName.trim(), code=joinCode.trim().toUpperCase()
    if(!n) return setNotice('Enter your display name first.')
    if(!/^[A-Z0-9]{6}$/.test(code)) return setNotice('Group codes contain 6 letters or numbers.')
    setBusy(true); setNotice('')
    try {
      const exists=await db(`groups/${code}/name`)
      if(!exists) throw new Error('No group found with that code.')
      await db(`groups/${code}/members/${uid}`,'PUT',{name:n.slice(0,20),updated:Date.now(),total:0,streak:0,days:{}})
      persistProfile({name:n.slice(0,20),code})
      setModal(''); setPage('Groups')
    } catch(e) { setNotice(`Couldn't join group: ${e.message}`) }
    finally { setBusy(false) }
  }
  async function rename() {
    const n=displayName.trim()
    if(!n) return
    setBusy(true)
    try {
      if(profile.code) await uploadMember(n)
      persistProfile({...profile,name:n.slice(0,20)})
      setModal(''); await refresh()
    } catch(e) { setNotice(e.message) }
    finally { setBusy(false) }
  }
  async function leaveGroup() {
    if(!profile.code) return
    setBusy(true)
    try { await db(`groups/${profile.code}/members/${uid}`,'DELETE'); persistProfile({...profile,code:''}); setGroup(null); setMembers([]); setModal('') }
    catch(e) { setNotice(e.message) }
    finally { setBusy(false) }
  }
  const nav=[['Overview',Home],['Focus timer',Timer],['Groups',Users],['Leaderboard',Trophy],['Statistics',BarChart3]]
  const pageTitle = page==='Overview'?'Good to see you.':page
  const fmtTime = s => `${String(Math.floor(s/60)).padStart(2,'0')}:${String(s%60).padStart(2,'0')}`

  if (authLoading) {
    return <div style={{minHeight:'100vh',display:'grid',placeItems:'center',background:'#090d18',color:'#fff'}}>
      Checking your FocusLock account…
    </div>
  }

  if (!user) {
    return <div style={{minHeight:'100vh',display:'grid',placeItems:'center',padding:24,background:'#090d18',color:'#fff'}}>
      <div style={{width:'100%',maxWidth:420,padding:32,border:'1px solid #293247',borderRadius:20,background:'#111827',textAlign:'center'}}>
        <div style={{display:'flex',justifyContent:'center',marginBottom:16}}><ShieldCheck size={42}/></div>
        <h1 style={{margin:'0 0 8px'}}>Welcome to FocusLock</h1>
        <p style={{color:'#aab4c7',lineHeight:1.6}}>Sign in with Google to access your focus space, groups and statistics.</p>
        {authError && <p style={{color:'#ff8585',fontSize:13,overflowWrap:'anywhere'}}>{authError}</p>}
        <button className="primary-btn full" onClick={login}>Continue with Google</button>
      </div>
    </div>
  }

  return <div className="app-shell">
    <aside className="sidebar">
      <div className="brand"><div className="brand-mark"><ShieldCheck size={21}/></div><span>focus<span className="brand-light">lock</span></span><span className="brand-dot">.</span></div>
      <div className="workspace-label">WORKSPACE</div>
      <div className="workspace"><div className="workspace-avatar">F</div><div><b>Personal space</b><small>Free workspace</small></div><ChevronDown size={15}/></div>
      <div className="nav-label">MENU</div>
      <nav>{nav.map(([label,Icon])=><button key={label} className={`nav-item ${page===label?'active':''}`} onClick={()=>setPage(label)}><Icon size={18}/><span>{label}</span>{label==='Groups'&&group?<i className="nav-indicator"/>:null}</button>)}</nav>
      <div className="sidebar-bottom">
        <div className="upgrade-card"><div className="upgrade-icon"><Sparkles size={17}/></div><b>Make focus a habit</b><p>Small sessions. Consistent progress.</p><button onClick={()=>setPage('Focus timer')}>Start a session <ArrowUpRight size={14}/></button></div>
        <button className="nav-item" onClick={()=>setModal('profile')}><Settings2 size={18}/>Settings</button>
        <div className="user-mini"><div className="avatar">{(profile.name||'G').slice(0,1).toUpperCase()}</div><div><b>{profile.name||'Guest user'}</b><small>{group?.name||'Not in a group'}</small></div><MoreHorizontal size={17}/></div>
      </div>
    </aside>
    <main className="main">
      <header className="topbar"><div className="crumb"><span>Workspace</span><ChevronRight size={14}/><b>{page}</b></div><div className="top-actions"><div className="online"><i/> All systems operational</div><button className="icon-btn" title="Refresh" onClick={refresh}><RefreshCw size={17}/></button><button className="icon-btn" title="Profile" onClick={()=>setModal('profile')}><div className="avatar small">{(profile.name||'G').slice(0,1).toUpperCase()}</div></button></div></header>
      <section className="content">
        <div className="page-heading"><div><div className="eyebrow"><Sparkles size={13}/> YOUR FOCUS SPACE</div><h1>{pageTitle}</h1><p>{page==='Overview'?'A little progress every day adds up. Here is your focus at a glance.':page==='Groups'?'Stay accountable and make progress together.':page==='Focus timer'?'Create a quiet space for your next focused session.':page==='Leaderboard'?'A little friendly competition goes a long way.':'Understand your consistency, one day at a time.'}</p></div><div className="date-pill"><CalendarDays size={15}/>{new Date().toLocaleDateString('en',{month:'long',day:'numeric',year:'numeric'})}</div></div>
        {notice&&<div className="notice"><span>{notice}</span><button onClick={()=>setNotice('')}><X size={15}/></button></div>}
        {page==='Overview'&&<Overview {...{profile,group,members,myToday,myWeek,myStreak,rank,weekBars,maxBar,goal,setGoal,setPage,setModal,period,setPeriod,ranked,value,refresh}}/>}
        {page==='Focus timer'&&<div className="timer-layout"><div className="panel timer-panel"><div className="panel-top"><div><span className="eyebrow">DEEP WORK SESSION</span><h2>Stay in the zone</h2></div><span className="live-tag"><i/> FOCUS MODE</span></div><div className="timer-ring"><div className="timer-inner"><span>TIME REMAINING</span><strong>{fmtTime(remaining)}</strong><small>{running?'Stay focused. You’ve got this.':'Ready when you are.'}</small></div></div><div className="timer-presets">{[25,45,60].map(m=><button onClick={()=>{setRunning(false);setRemaining(m*60);setTimerSeconds(m*60)}} className={timerSeconds===m*60?'selected':''}>{m} min</button>)}</div><div className="timer-actions"><button className="primary-btn" onClick={()=>{if(remaining===0)setRemaining(timerSeconds);setRunning(!running)}}>{running?'Pause session':'Start focusing'} <Zap size={16}/></button><button className="secondary-btn" onClick={()=>{setRunning(false);setRemaining(timerSeconds)}}>Reset</button></div><p className="muted center">This browser timer is separate. Your Android app's personal statistics sync to this account.</p></div><div className="panel session-side"><div className="panel-title"><Target size={18}/> Session tips</div><div className="tip"><span>01</span><div><b>Choose one task</b><p>Decide what “done” looks like before starting.</p></div></div><div className="tip"><span>02</span><div><b>Remove distractions</b><p>Use the FocusLock Android app to block distracting apps.</p></div></div><div className="tip"><span>03</span><div><b>Take a real break</b><p>Rest your eyes and move around between sessions.</p></div></div><div className="timer-local-note"><ShieldCheck size={15}/> Web timer sessions stay in this browser. Personal statistics from your Android app appear here when synced.</div></div></div>}
        {page==='Groups'&&<GroupsPage {...{profile,group,members,displayName,setDisplayName,groupName,setGroupName,joinCode,setJoinCode,setModal,setPage,refresh,ranked,value,period,setPeriod,busy}}/>}
        {page==='Leaderboard'&&<Leaderboard {...{ranked,value,period,setPeriod,uid,group}}/>}
        {page==='Statistics'&&<Statistics {...{weekBars,maxBar,myToday,myWeek,myTotal,myStreak,bestStreak,sessionsTotal,attemptsTotal,appCount,exitCount}}/>}
      </section>
    </main>
    {modal&&<div className="modal-backdrop" onClick={()=>setModal('')}><div className="modal" onClick={e=>e.stopPropagation()}><div className="modal-head"><div><span className="eyebrow">FOCUSLOCK</span><h2>{modal==='create'?'Create a group':modal==='join'?'Join a group':'Your profile'}</h2></div><button className="icon-btn" onClick={()=>setModal('')}><X size={18}/></button></div>
      {modal==='create'&&<form onSubmit={createGroup}><label>Your display name</label><input value={displayName} onChange={e=>setDisplayName(e.target.value.slice(0,20))} placeholder="e.g. Alex" required/><label>Group name</label><input value={groupName} onChange={e=>setGroupName(e.target.value.slice(0,30))} placeholder="e.g. Study Squad" required/><button className="primary-btn full" disabled={busy}>{busy?'Creating…':'Create group'} <Plus size={16}/></button></form>}
      {modal==='join'&&<form onSubmit={joinGroup}><label>Your display name</label><input value={displayName} onChange={e=>setDisplayName(e.target.value.slice(0,20))} placeholder="e.g. Alex" required/><label>Six-character group code</label><input value={joinCode} onChange={e=>setJoinCode(e.target.value.toUpperCase().replace(/[^A-Z0-9]/g,'').slice(0,6))} placeholder="ABC234" required/><button className="primary-btn full" disabled={busy}>{busy?'Joining…':'Join group'} <ChevronRight size={16}/></button></form>}
      {modal==='profile'&&<form onSubmit={rename}><label>Display name</label><input value={displayName} onChange={e=>setDisplayName(e.target.value.slice(0,20))} placeholder="Your name" required/><label>Current group</label><div className="readonly">{group?.name||'Not in a group'} {profile.code&&<span>{profile.code}</span>}</div><button className="primary-btn full" disabled={busy}>Save profile <Check size={16}/></button>{profile.code&&<button type="button" className="danger-btn full" onClick={()=>setModal('leave')}>Leave current group <LogOut size={15}/></button>}<button type="button" className="secondary-btn full" onClick={()=>signOut(auth)}>Sign out</button></form>}
      {modal==='leave'&&<div><p className="modal-copy">Leave {group?.name||'this group'}? Your member entry will be removed.</p><button className="danger-btn full" onClick={leaveGroup}>Yes, leave group</button><button className="secondary-btn full" onClick={()=>setModal('profile')}>Cancel</button></div>}
    </div></div>}
    <footer className="mobile-nav">{nav.map(([label,Icon])=><button className={page===label?'active':''} onClick={()=>setPage(label)}><Icon size={19}/><small>{label==='Overview'?'Home':label==='Focus timer'?'Focus':label==='Leaderboard'?'Ranks':label}</small></button>)}</footer>
  </div>
}
function StatCard({icon:Icon,label,value,detail,trend}) {return <div className="stat-card"><div className="stat-top"><span className="stat-icon"><Icon size={18}/></span>{trend&&<span className="trend"><ArrowUpRight size={13}/>{trend}</span>}</div><span className="stat-label">{label}</span><strong>{value}</strong><small>{detail}</small></div>}
function Overview(p) {
 const top=p.ranked[0]
 return <><div className="stats-grid"><StatCard icon={Clock3} label="FOCUS TODAY" value={fmt(p.myToday)} detail="Minutes focused today"/><StatCard icon={CalendarDays} label="LAST 7 DAYS" value={fmt(p.myWeek)} detail="Your weekly focus"/><StatCard icon={Flame} label="CURRENT STREAK" value={`${p.myStreak} days`} detail="Keep showing up"/><StatCard icon={Trophy} label="GROUP RANK" value={p.rank?`#${p.rank}`:'—'} detail={p.group?`Among ${p.members.length} members`:'Join a group to rank'}/></div>
 <div className="dashboard-grid"><div className="panel chart-panel"><div className="panel-head"><div><span className="eyebrow">YOUR ACTIVITY</span><h2>Focus overview</h2><p>Minutes focused over the last 7 days</p></div><button className="select-btn" onClick={()=>p.setPage('Statistics')}>View details <ChevronRight size={14}/></button></div><div className="chart"><div className="chart-y"><span>2h</span><span>1h</span><span>0</span></div><div className="bars">{p.weekBars.map((b,i)=><div className="bar-col"><div className="bar-wrap"><div className="bar" style={{height:`${Math.max(3,b.value/p.maxBar*100)}%`}} title={`${b.value} min`}/></div><small>{b.label}</small></div>)}</div></div></div>
 <div className="panel goal-panel"><div className="panel-title"><Target size={18}/> Daily goal</div><div className="goal-number"><strong>{fmt(p.myToday)}</strong><span> / {fmt(p.goal)}</span></div><div className="progress"><i style={{width:`${Math.min(100,p.myToday/p.goal*100)}%`}}/></div><div className="goal-foot"><span>{Math.min(100,Math.round(p.myToday/p.goal*100))}% completed</span><button onClick={()=>p.setGoal(Math.min(600,p.goal+30))}>Edit goal</button></div><div className="goal-note"><Sparkles size={15}/> Consistency beats intensity. Keep going.</div><button className="primary-btn full" onClick={()=>p.setPage('Focus timer')}>Start focus session <ArrowUpRight size={15}/></button></div>
 <div className="panel leaderboard-panel"><div className="panel-head"><div><span className="eyebrow">YOUR COMMUNITY</span><h2>{p.group?.name||'Study group'}</h2><p>{p.group?`${p.members.length} members · 7 day ranking`:'Create a group and invite friends'}</p></div><button className="text-btn" onClick={()=>p.setPage('Leaderboard')}>See all <ChevronRight size={14}/></button></div>{p.group?p.ranked.slice(0,4).map((m,i)=><div className={`rank-row ${m.uid===localStorage.getItem('focuslock_uid')?'is-me':''}`}><span className="rank-no">{i===0?'🥇':i===1?'🥈':i===2?'🥉':`0${i+1}`}</span><span className="rank-avatar">{m.name.slice(0,1).toUpperCase()}</span><span className="rank-name">{m.name}{m.uid===localStorage.getItem('focuslock_uid')?' (you)':''}<small>{m.streak} day streak</small></span><b>{fmt(p.value(m,'7 days'))}</b></div>):<div className="empty"><Users size={25}/><b>No group yet</b><p>Join a group to compare progress.</p><button className="secondary-btn" onClick={()=>p.setModal('join')}>Join a group</button></div>}</div>
 <div className="panel quick-panel"><div className="panel-title"><Zap size={18}/> Quick actions</div><button onClick={()=>p.setPage('Focus timer')}><span><Timer size={17}/>Start a focus session</span><ChevronRight size={16}/></button><button onClick={()=>p.setModal('create')}><span><Plus size={17}/>Create a study group</span><ChevronRight size={16}/></button><button onClick={()=>p.setModal('join')}><span><Users size={17}/>Join with a code</span><ChevronRight size={16}/></button></div></div></>
}
function GroupsPage(p) {
 return <div className="groups-layout">{p.group?<><div className="panel group-hero"><div><span className="eyebrow">YOUR STUDY COMMUNITY</span><h2>{p.group.name}</h2><p>Stay accountable. Grow together.</p></div><div className="group-code"><small>INVITE CODE</small><b>{p.group.code}</b><button onClick={()=>navigator.clipboard?.writeText(p.group.code)}><Copy size={14}/> Copy</button></div></div><div className="group-actions"><button className="secondary-btn" onClick={p.refresh}><RefreshCw size={15}/> Refresh group</button><button className="secondary-btn" onClick={()=>p.setModal('profile')}>Edit profile</button></div><div className="panel"><div className="panel-head"><div><h2>Group members</h2><p>{p.members.length} people in your group</p></div><span className="live-tag"><i/> LIVE SYNC</span></div>{p.members.map(m=><div className="member-row"><span className="rank-avatar">{m.name.slice(0,1).toUpperCase()}</span><div className="member-info"><b>{m.name}{m.uid===localStorage.getItem('focuslock_uid')?' (you)':''}</b><small>{m.streak} day streak · {fmt(m.total)} total</small></div><div className="member-today"><b>{fmt(m.days?.[todayKey()]||0)}</b><small>today</small></div></div>)}</div><button className="danger-link" onClick={()=>p.setModal('leave')}><LogOut size={15}/> Leave group</button></>:<div className="no-group"><div className="empty-icon"><Users size={28}/></div><h2>Find your people.</h2><p>Create a study group or join one with a six-character invite code. Your Android app and this website share the same group.</p><div className="no-group-actions"><button className="primary-btn" onClick={()=>p.setModal('create')}><Plus size={16}/> Create a group</button><button className="secondary-btn" onClick={()=>p.setModal('join')}>Join with a code <ChevronRight size={15}/></button></div></div>}</div>
}
function Leaderboard(p) {
 return <div className="panel"><div className="panel-head"><div><span className="eyebrow">GROUP PERFORMANCE</span><h2>{p.group?.name||'Leaderboard'}</h2><p>See how your group is progressing.</p></div><div className="period-tabs">{['Today','7 days','All time'].map(x=><button className={p.period===x?'active':''} onClick={()=>p.setPeriod(x)}>{x}</button>)}</div></div>{p.group?p.ranked.map((m,i)=><div className="leader-line"><b className="leader-rank">{i+1}</b><span className="rank-avatar">{m.name.slice(0,1).toUpperCase()}</span><span className="rank-name">{m.name}{m.uid===localStorage.getItem('focuslock_uid')?' (you)':''}<small>{m.streak} day streak</small></span><strong>{fmt(p.value(m,p.period))}</strong></div>):<div className="empty"><Users size={26}/><p>Join a group to see its leaderboard.</p></div>}</div>
}
function Statistics(p) {
 return <><div className="stats-grid"><StatCard icon={Clock3} label="TODAY" value={fmt(p.myToday)} detail="Focus minutes"/><StatCard icon={CalendarDays} label="THIS WEEK" value={fmt(p.myWeek)} detail="Last 7 days"/><StatCard icon={Flame} label="STREAK" value={`${p.myStreak} days`} detail="Consecutive goal days"/><StatCard icon={Gauge} label="ALL TIME" value={fmt(p.myTotal)} detail="Total focus"/></div><div className="stats-grid" style={{marginTop:16}}><StatCard icon={Check} label="SESSIONS" value={p.sessionsTotal} detail="Completed sessions"/><StatCard icon={ShieldCheck} label="BLOCKED ATTEMPTS" value={p.attemptsTotal} detail="Distraction attempts"/><StatCard icon={Trophy} label="BEST STREAK" value={`${p.bestStreak} days`} detail="Personal record"/><StatCard icon={Activity} label="APPS TRACKED" value={p.appCount} detail={`${p.exitCount} emergency exits logged`}/></div><div className="panel chart-panel"><div className="panel-head"><div><span className="eyebrow">CONSISTENCY</span><h2>Your weekly activity</h2><p>Daily focus time, synced from your Android app</p></div></div><div className="chart large"><div className="chart-y"><span>2h</span><span>1h</span><span>0</span></div><div className="bars">{p.weekBars.map(b=><div className="bar-col"><div className="bar-wrap"><div className="bar" style={{height:`${Math.max(3,b.value/p.maxBar*100)}%`}}/></div><small>{b.label}</small><em>{fmt(b.value)}</em></div>)}</div></div></div></>
}
createRoot(document.getElementById('root')).render(<App/>)
