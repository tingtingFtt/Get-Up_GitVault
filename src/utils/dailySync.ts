import {Capacitor,registerPlugin} from '@capacitor/core';
import {activeUpdateCheckIssue,type UpdateCheckIssue} from './updateCheckIssue';
import {pullSourceOf,sourceOf,type ProjectSource,type UploadTarget} from './projectModel';
import {redactLog} from './operationLog';
export interface DailySettings {enabled:boolean;time:string;wifiOnly:boolean;chargingOnly:boolean;mode:'sync'|'check';scope:'bound'|'all'}
export const defaultDailySettings:DailySettings={enabled:false,time:'03:00',wifiOnly:true,chargingOnly:false,mode:'sync',scope:'bound'};
export interface DailyState {settings:DailySettings;running:boolean;message?:string;lastFinishedAt?:string;lastResult?:string;due?:boolean}
const nativeDailyPlugin=registerPlugin<{state():Promise<DailyState>;configure(value:DailySettings):Promise<DailyState>;cancel():Promise<void>;foregroundFinished(value:DailyResult&{message:string;scheduled:boolean}):Promise<void>;uiPaused(value:{epoch:number;busy:boolean}):Promise<{accepted:boolean}>;requestNotifications():Promise<{granted:boolean}>}>('GitVaultSchedule');
export const dailyPlugin={state:()=>nativeDailyPlugin.state(),configure:(v:DailySettings)=>nativeDailyPlugin.configure(v),cancel:()=>nativeDailyPlugin.cancel(),foregroundFinished:(v:DailyResult&{message:string;scheduled:boolean})=>nativeDailyPlugin.foregroundFinished(v),uiPaused:(v:{epoch:number;busy:boolean})=>nativeDailyPlugin.uiPaused(v),requestNotifications:()=>nativeDailyPlugin.requestNotifications()};
export const hasDailyScheduler=()=>Capacitor.isNativePlatform()&&Capacitor.getPlatform()==='android'&&Capacitor.isPluginAvailable('GitVaultSchedule');
export const dailyWorker=()=>typeof window!=='undefined'?(window as any).__gitvaultDailyWorker as {id:string;day:string;settings:DailySettings}|undefined:undefined;
export const dailyUiSuspended=()=>!!(typeof window!=='undefined'&&(window as any).__gitvaultDailyUiSuspended);
export type DailyProject=ProjectSource&{id:string;origin?:ProjectSource;primarySource?:ProjectSource;uploadTarget?:UploadTarget;branchTargets?:Record<string,UploadTarget>;dailySync?:boolean;accountState?:string;creationReservation?:unknown;pendingSwitch?:unknown;updateCheckIssue?:UpdateCheckIssue;checkError?:string;latestCommitSha:string;token?:string};
export function dailySkip(p:DailyProject,s:DailySettings){
 if(p.dailySync===false)return '项目已关闭每日任务';
 if(activeUpdateCheckIssue(p))return '来源异常，等待手动复查';
 if(p.accountState==='pending'||p.creationReservation||p.pendingSwitch)return '目标关系尚待确认';
 if(s.scope==='bound'&&(!p.uploadTarget?.id||!p.uploadTarget.branch))return '尚未固定上传仓库和分支';
}
export function dailyFingerprint(p:DailyProject){const s=pullSourceOf(p),t=p.uploadTarget;return JSON.stringify([s.owner.toLowerCase(),s.repo.toLowerCase(),s.repositoryId||null,s.branch,t?.id||null,t?.owner.toLowerCase(),t?.repo.toLowerCase(),t?.branch,sourceOf(p).branch,p.dailySync]);}
interface Item {fingerprint:string;status:'pending'|'success'|'skipped'|'failed';attempts:number;message?:string}
interface Journal {version:1;day:string;settings:string;items:Record<string,Item>}
export interface DailyResult {success:number;failed:number;skipped:number;remaining:number;cancelled:boolean;retry:boolean}
/** Checkpoint orchestration only. The ordinary update function owns binding,
 * branch/history verification, Git transfer and source-cache destruction. */
export async function runDailyProjects<T extends DailyProject>(o:{projects:()=>T[];settings:DailySettings;day:string;signal:AbortSignal;storage:Pick<Storage,'getItem'|'setItem'>;run:(project:T,write:boolean)=>Promise<string>;flush:()=>Promise<void>;log:(project:T,status:'success'|'error'|'skipped'|'cancelled',message:string)=>void;progress?:(message:string)=>void;resume?:boolean;secrets?:string[]}):Promise<DailyResult>{
 const key='gitvault_daily_journal_v1',signature=JSON.stringify(o.settings);let journal:Journal|undefined;
 try{const v=JSON.parse(o.storage.getItem(key)||'null');if(o.resume!==false&&v?.version===1&&v.day===o.day&&v.settings===signature&&v.items&&typeof v.items==='object'&&!Array.isArray(v.items))journal=v;}catch{}
 journal??={version:1,day:o.day,settings:signature,items:{}};
 journal.items=Object.assign(Object.create(null),journal.items);
 const result:DailyResult={success:0,failed:0,skipped:0,remaining:0,cancelled:false,retry:false},save=()=>o.storage.setItem(key,JSON.stringify(journal));
 const ids=o.projects().map(p=>p.id),targets=new Map<string,{sources:Set<string>;first:string}>();
 for(const p of o.projects()){if(dailySkip(p,o.settings)||!p.uploadTarget?.id)continue;const k=JSON.stringify([p.uploadTarget.id,p.uploadTarget.branch]),entry=targets.get(k)||{sources:new Set<string>(),first:p.id};const s=sourceOf(p);entry.sources.add(JSON.stringify([s.owner.toLowerCase(),s.repo.toLowerCase(),s.branch]));targets.set(k,entry);}
 for(const [index,id] of ids.entries()){
  if(o.signal.aborted){result.cancelled=true;break;}
  const p=o.projects().find(p=>p.id===id);if(!p)continue;
  const fingerprint=dailyFingerprint(p),previous=journal.items[id];
  if(previous?.fingerprint===fingerprint&&['success','skipped'].includes(previous.status)){result.skipped++;continue;}
  const item:Item=previous?.fingerprint===fingerprint?previous:{fingerprint,status:'pending',attempts:0};journal.items[id]=item;
  const target=p.uploadTarget,group=target?targets.get(JSON.stringify([target.id,target.branch])):undefined;
  const reason=dailySkip(p,o.settings)||(group&&group.sources.size>1?'多个来源占用同一目标分支，需手动核对':group&&group.first!==id?'同源目标分支由其他项目记录处理，避免重复上传':undefined);
  if(reason||item.attempts>=3){item.status='skipped';item.message=reason||'今日重试次数已达上限，保留进度待处理';o.log(p,'skipped',item.message);result.skipped++;save();continue;}
  item.status='pending';item.attempts++;save();o.progress?.(`每日任务 ${index+1}/${ids.length} · ${p.owner}/${p.repo}`);
  try{const message=await o.run(p,o.settings.mode==='sync'&&!!target?.id&&!!target.branch);await o.flush();item.status='success';item.message=redactLog(message,o.secrets||[],1200);o.log(p,'success',item.message);result.success++;}
  catch(error){
   if(o.signal.aborted||(error as any)?.name==='AbortError'||(error as any)?.code==='CANCELLED'){item.attempts=Math.max(0,item.attempts-1);item.status='pending';result.cancelled=true;o.log(p,'cancelled','每日任务已停止，已完成结果保留');save();break;}
   const review=['NEEDS_CONFIRMATION','LOCAL_CHANGES'].includes((error as any)?.code);item.status=review?'skipped':'failed';item.message=redactLog((error as Error).message||String(error),o.secrets||[],1200);o.log(p,review?'skipped':'error',item.message);if(review)result.skipped++;else result.failed++;
  }save();
 }
 for(const id of Object.keys(journal.items))if(!ids.includes(id))delete journal.items[id];save();
 result.remaining=ids.filter(id=>{const p=o.projects().find(p=>p.id===id);if(!p||dailySkip(p,o.settings))return false;const item=journal!.items[id];return !item||item.fingerprint!==dailyFingerprint(p)||item.status==='pending'||item.status==='failed'&&item.attempts<3;}).length;
 result.retry=!result.cancelled&&result.remaining>0;return result;
}
