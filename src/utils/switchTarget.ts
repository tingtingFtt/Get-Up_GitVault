import {parseRepository} from './githubClient';
import {sameTarget,type TargetIdentity} from './targetLifecycle';
/** Normalize a bare name, owner/repo or GitHub URL before comparing a lease. */
export function switchTarget(name:string,login:string,mode:'create'|'existing'):TargetIdentity{
 const value=name.trim();const target=mode==='create'?{owner:login,repo:value}:parseRepository(value.includes('/')?value:`${login}/${value}`);
 if(!/^[A-Za-z0-9._-]{1,100}$/.test(target.repo)||/^\.+$/.test(target.repo))throw new Error('新仓库名称无效');
 return {owner:target.owner,repo:target.repo};
}
export function sameSwitchTarget(previous:{name:string;mode:'create'|'existing';expectedId?:number},next:TargetIdentity,login:string){return sameTarget({...switchTarget(previous.name,login,previous.mode),id:previous.expectedId},next);}
