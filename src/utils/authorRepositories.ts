import {githubApi} from './githubClient';
import {sourceOf,pullSourceOf,type ProjectSource,type UploadTarget} from './projectModel';
import {activeUpdateCheckIssue,type UpdateCheckIssue} from './updateCheckIssue';
export interface PublicAuthor {id:number;login:string;type:'User'|'Organization';remark:string;tags:string[];nextPage:number;complete:boolean;count:number;baselineIds:number[];seenIds:number[];newIds:number[];lastFetchedAt?:string}
export interface AuthorRepository {authorId:number;id:number;owner:string;name:string;url:string;description:string;branch:string;fork:boolean;archived:boolean;language:string;updatedAt:string}
const loginPattern=/^[a-z\d](?:[a-z\d-]{0,37}[a-z\d])?$/i;
export function parseAuthorLink(input:string){
 let value=input.trim().replace(/^@/,'');
 if(/^(?:https?:\/\/|github\.com\/)/i.test(value)){
  const url=new URL(value.includes('://')?value:'https://'+value);
  if(url.protocol!=='https:'||url.hostname.toLowerCase()!=='github.com'||url.username||url.password||url.port)throw new Error('请输入 GitHub 作者或组织主页链接');
  const parts=url.pathname.split('/').filter(Boolean);
  if(parts[0]==='orgs'&&parts.length>=2&&parts.length<=3&&(!parts[2]||parts[2]==='repositories'))value=parts[1];
  else if(parts.length===1)value=parts[0];else throw new Error('请输入作者主页，而不是具体仓库链接');
 }
 if(!loginPattern.test(value))throw new Error('请输入有效的 GitHub 用户名或作者主页链接');return value;
}
export async function authorProfile(input:string,token:string,signal:AbortSignal):Promise<PublicAuthor>{
 const value=await githubApi(`/users/${encodeURIComponent(parseAuthorLink(input))}`,token,{},signal);
 if(!Number.isSafeInteger(value.id)||value.id<=0||typeof value.login!=='string'||!loginPattern.test(value.login)||!['User','Organization'].includes(value.type))throw new Error('GitHub 返回的作者信息无效');
 return {id:value.id,login:value.login,type:value.type,remark:'',tags:[],nextPage:1,complete:false,count:0,baselineIds:[],seenIds:[],newIds:[]};
}
export async function authorRepositoryPage(author:PublicAuthor,token:string,signal:AbortSignal){
 const path=author.type==='Organization'?`/orgs/${encodeURIComponent(author.login)}/repos?type=public`:`/users/${encodeURIComponent(author.login)}/repos?type=owner`;
 const raw=await githubApi(`${path}&sort=full_name&direction=asc&per_page=100&page=${author.nextPage}`,token,{},signal);
 if(!Array.isArray(raw)||raw.length>100)throw new Error('GitHub 返回的仓库列表无效');
 const repos:AuthorRepository[]=[];
 for(const r of raw){
  // Explicitly exclude private/internal results even if a token has wider access.
  if(r.private!==false||r.visibility&&r.visibility!=='public')continue;
  if(r.owner?.id!==author.id||typeof r.owner?.login!=='string'||r.owner.login.toLowerCase()!==author.login.toLowerCase())continue;
  if(!Number.isSafeInteger(r.id)||r.id<=0||typeof r.name!=='string'||!/^[-.\w]{1,100}$/.test(r.name))throw new Error('GitHub 返回了无效的仓库身份');
  repos.push({authorId:author.id,id:r.id,owner:r.owner.login,name:r.name,url:`https://github.com/${r.owner.login}/${r.name}`,description:typeof r.description==='string'?r.description.slice(0,4000):'',branch:typeof r.default_branch==='string'?r.default_branch:'',fork:r.fork===true,archived:r.archived===true,language:typeof r.language==='string'?r.language:'',updatedAt:typeof r.updated_at==='string'?r.updated_at:''});
 }
 return {repos,complete:raw.length<100};
}
export function nextAuthorPage(author:PublicAuthor,repos:AuthorRepository[],complete:boolean):PublicAuthor{
 const seenIds=[...new Set([...author.seenIds,...repos.map(r=>r.id)])],baseline=new Set(author.baselineIds);
 return {...author,nextPage:author.nextPage+1,seenIds,newIds:seenIds.filter(id=>!baseline.has(id)),count:complete?seenIds.length:new Set([...author.baselineIds,...seenIds]).size,complete,lastFetchedAt:new Date().toISOString()};
}
type Project=ProjectSource&{origin?:ProjectSource;primarySource?:ProjectSource;uploadTarget?:UploadTarget;branchTargets?:Record<string,UploadTarget>;forkTarget?:{id?:number;owner:string;repo:string};forkScope?:string;accountState?:string;remoteSnapshot?:unknown;privateRepoUrl?:string;updateCheckIssue?:UpdateCheckIssue;checkError?:string};
export interface AuthorRepoStatus {imported:boolean;uploaded:boolean;forked:boolean;issue:boolean;pending:boolean;labels:string[]}
export function authorProjectIndex(projects:Project[]){
 const ids=new Map<number,Set<string>>(),names=new Map<string,Set<string>>();
 const add=(r:{id?:number;repositoryId?:number;owner:string;repo:string},labels:string[])=>{const id=r.id||r.repositoryId,key=`${r.owner}/${r.repo}`.toLowerCase(),set=(id?ids.get(id):names.get(key))||new Set<string>();for(const label of labels)set.add(label);if(id)ids.set(id,set);else names.set(key,set);};
 for(const p of projects){const labels=['已导入'];if(p.forkTarget||p.forkScope==='full'||p.uploadTarget?.kind==='full')labels.push('已分叉');if(p.remoteSnapshot||p.privateRepoUrl||p.accountState==='synced')labels.push('已上传');if(p.accountState==='pending')labels.push('待确认');if(activeUpdateCheckIssue(p))labels.push('来源异常');add(sourceOf(p),labels);if(p.primarySource)add(pullSourceOf(p),labels);for(const t of [p.uploadTarget,p.forkTarget,...Object.values(p.branchTargets||{})])if(t)add(t,labels);}
 return (repo:AuthorRepository):AuthorRepoStatus=>{const labels=[...new Set([...(ids.get(repo.id)||[]),...(names.get(`${repo.owner}/${repo.name}`.toLowerCase())||[])])];return {labels,imported:labels.includes('已导入'),uploaded:labels.includes('已上传'),forked:labels.includes('已分叉'),issue:labels.includes('来源异常'),pending:labels.includes('待确认')};};
}
export function filterAuthorRepositories(repos:AuthorRepository[],options:{query:string;kind:string;archive:string;status:string;newIds:number[]},status:(repo:AuthorRepository)=>AuthorRepoStatus){const words=options.query.toLowerCase().trim().split(/\s+/).filter(Boolean),fresh=new Set(options.newIds);return repos.filter(r=>{const s=status(r),text=`${r.owner}/${r.name} ${r.description} ${r.language}`.toLowerCase();return words.every(w=>text.includes(w))&&(options.kind==='all'||(options.kind==='fork')===r.fork)&&(options.archive==='all'||(options.archive==='archived')===r.archived)&&(options.status==='all'||options.status==='new'&&fresh.has(r.id)||options.status==='unimported'&&!s.imported||options.status==='imported'&&s.imported||options.status==='uploaded'&&s.uploaded||options.status==='forked'&&s.forked||options.status==='issues'&&s.issue);});}
