import {useEffect,useState} from 'react';
import {dailyPlugin,defaultDailySettings,hasDailyScheduler,type DailySettings,type DailyState} from '../utils/dailySync';
import {appDialog} from '../utils/appDialog';
export default function DailySyncSettings({busy,onRun,onSaved}:{busy:boolean;onRun:(settings:DailySettings)=>Promise<void>;onSaved?:()=>void}){
 const [state,setState]=useState<DailyState>({settings:defaultDailySettings,running:false}),[settings,setSettings]=useState(defaultDailySettings),[saving,setSaving]=useState(false),[error,setError]=useState('');const available=hasDailyScheduler();
 useEffect(()=>{if(!available)return;let disposed=false;void dailyPlugin.state().then(v=>{if(!disposed){setState(v);setSettings(v.settings);}}).catch(e=>{if(!disposed)setError(e.message);});return()=>{disposed=true;};},[available]);
 const save=async()=>{setSaving(true);setError('');try{if(settings.enabled&&!((await dailyPlugin.requestNotifications()).granted))throw new Error('请允许任务通知，以便查看进度和取消后台同步。');const value=await dailyPlugin.configure(settings);setState(value);setSettings(value.settings);appDialog.notify(settings.enabled?'每日后台任务已开启，项目单独开关仍生效。':'每日后台任务已关闭。');onSaved?.();}catch(e){setError((e as Error).message);}finally{setSaving(false);}};
 const input='w-full min-w-0 bg-[#FAF8F5] border border-[#DFD8CE] rounded-xl px-3 py-2 text-xs';
 return <section aria-label="每日后台同步" className="bg-white border border-[#E5DFD7] rounded-2xl p-4 flex flex-col gap-3 min-w-0">
 <h3 className="font-semibold text-[#474239] text-sm">每日后台检查与自动同步</h3>
 <p className="text-xs text-[#7A7367] leading-relaxed">APK 按设备本地时间每天检查，有变化时更新固定目标分支。来源异常、需要确认或冲突的项目会暂停处理。省电和运行配额可能推迟任务，强行停止应用后需重新打开。</p>
 {!available&&<p className="text-xs text-[#8C5D54]">当前环境不支持原生后台任务，请使用包含此功能的新版 APK。</p>}
 <fieldset disabled={!available||saving||busy} className="flex flex-col gap-3 min-w-0 disabled:opacity-60">
 <label className="flex items-center gap-2 text-xs"><input aria-label="开启每日后台同步" type="checkbox" checked={settings.enabled} onChange={e=>setSettings({...settings,enabled:e.target.checked})}/>开启每日后台任务</label>
 <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 min-w-0"><label className="text-xs flex flex-col gap-1">每天开始时间<input aria-label="每日任务时间" type="time" value={settings.time} onChange={e=>setSettings({...settings,time:e.target.value})} className={input}/></label>
 <label className="text-xs flex flex-col gap-1">执行方式<select aria-label="每日任务方式" value={settings.mode} onChange={e=>setSettings({...settings,mode:e.target.value as DailySettings['mode']})} className={input}><option value="sync">检查并自动更新上传／分叉同步</option><option value="check">仅检查更新</option></select></label>
 <label className="text-xs flex flex-col gap-1">参与范围<select aria-label="每日任务范围" value={settings.scope} onChange={e=>setSettings({...settings,scope:e.target.value as DailySettings['scope']})} className={input}><option value="bound">已固定仓库的项目</option><option value="all">全部项目（未绑定项目只检查）</option></select></label></div>
 <div className="flex flex-wrap gap-4 text-xs"><label className="flex items-center gap-2"><input type="checkbox" checked={settings.wifiOnly} onChange={e=>setSettings({...settings,wifiOnly:e.target.checked})}/>仅使用不限流量网络</label><label className="flex items-center gap-2"><input type="checkbox" checked={settings.chargingOnly} onChange={e=>setSettings({...settings,chargingOnly:e.target.checked})}/>仅充电时运行</label></div>
 <div className="flex flex-wrap gap-2"><button type="button" onClick={()=>void save()} className="rounded-xl px-3 py-2 text-xs bg-[#8E9F8B] text-white">{saving?'保存中…':'保存每日任务设置'}</button><button type="button" onClick={()=>void onRun(settings)} className="rounded-xl px-3 py-2 text-xs bg-[#FAF8F5] border border-[#DFD8CE]">立即执行一次</button></div></fieldset>
 {state.message&&<p role="status" className="text-xs text-[#7A7367] break-all">{state.message}</p>}{state.lastFinishedAt&&<p className="text-xs text-[#7A7367] break-all">上次结束：{new Date(state.lastFinishedAt).toLocaleString()} · {state.lastResult}</p>}
 {state.running&&<button type="button" onClick={()=>void dailyPlugin.cancel().then(()=>setState({...state,message:'正在停止后台任务，已完成结果保留'})).catch(e=>setError(e.message))} className="self-start px-3 py-2 text-xs border border-[#DFD8CE] rounded-xl">取消本次后台任务</button>}
 {error&&<p role="alert" className="text-xs text-[#8C5D54] break-all">{error}</p>}
 </section>;
}
