export type GoogleAccount = { email: string; name?: string; picture?: string };
declare global { interface Window { google?: { accounts: { oauth2: { initTokenClient: (c: any) => { requestAccessToken: (o?: any) => void } } } } } }
let tokenClient: ReturnType<NonNullable<Window["google"]>["accounts"]["oauth2"]["initTokenClient"]> | null = null;
let pending: ((value: {token:string;expiresIn:number}) => void) | null = null;
let pendingReject: ((reason: Error) => void) | null = null;
let cachedGrant: {token:string;expiresAt:number;account:GoogleAccount} | null = null;
const clientId = import.meta.env.VITE_GOOGLE_CLIENT_ID as string | undefined;
export function googleReady(){ return Boolean(clientId && window.google?.accounts?.oauth2); }
export async function authorizeDrive(selectAccount = false, expectedEmail?:string): Promise<{token:string;account:GoogleAccount}> {
  if (!clientId) throw new Error("Add VITE_GOOGLE_CLIENT_ID to the web deployment environment first.");
  if (!window.google?.accounts?.oauth2) throw new Error("Google Identity Services did not load. Check your connection and refresh.");
  if (!selectAccount && cachedGrant && cachedGrant.expiresAt>Date.now()+60_000 && (!expectedEmail || cachedGrant.account.email.toLowerCase()===expectedEmail.toLowerCase())) return {token:cachedGrant.token,account:cachedGrant.account};
  if (selectAccount || (expectedEmail && cachedGrant && cachedGrant.account.email.toLowerCase()!==expectedEmail.toLowerCase())) cachedGrant=null;
  const grant = await new Promise<{token:string;expiresIn:number}>((resolve,reject)=>{
    pending=resolve; pendingReject=reject;
    tokenClient=window.google!.accounts.oauth2.initTokenClient({client_id:clientId,scope:"openid email profile https://www.googleapis.com/auth/drive.readonly https://www.googleapis.com/auth/drive.file",include_granted_scopes:true,callback:(r:any)=>{if(r.error){pendingReject?.(new Error(r.error_description||r.error));}else pending?.({token:r.access_token,expiresIn:Number(r.expires_in)||3600});pending=null;pendingReject=null;},error_callback:(e:any)=>{const kind=String(e?.type||"");const message=kind==="popup_failed_to_open"?"Google sign-in popup was blocked. Allow popups for the ColorNest website, disable popup-blocking for this site, and try again.":kind==="popup_closed"?"The Google sign-in window closed before authorization completed. Reopen it, choose your Google account, and approve the requested Drive access.":e?.message||`Google sign-in could not complete (${kind||"unknown popup error"}). Check popup permissions and try again.`;pendingReject?.(new Error(message));pending=null;pendingReject=null;}});
    tokenClient.requestAccessToken({prompt:selectAccount?"select_account":"",login_hint:expectedEmail});
  });
  const response=await fetch("https://www.googleapis.com/oauth2/v3/userinfo",{headers:{Authorization:`Bearer ${grant.token}`}});
  if(!response.ok) throw new Error("Google did not return the signed-in account profile.");
  const profile=await response.json();
  const account={email:profile.email,name:profile.name,picture:profile.picture};
  if(expectedEmail && account.email.toLowerCase()!==expectedEmail.toLowerCase()) throw new Error(`Google returned ${account.email}, not the selected account ${expectedEmail}. Choose the intended account and retry.`);
  cachedGrant={token:grant.token,expiresAt:Date.now()+grant.expiresIn*1000,account};
  return {token:grant.token,account};
}
async function drive<T>(token:string,path:string,init:RequestInit={}):Promise<T>{const r=await fetch(`https://www.googleapis.com/drive/v3/${path}`,{...init,headers:{Authorization:`Bearer ${token}`,...(init.headers||{})}});if(!r.ok)throw new Error(`Google Drive error ${r.status}: ${(await r.text()).slice(0,240)}`);return r.json() as Promise<T>;}
async function folder(token:string,name:string,parent="root"){const q=encodeURIComponent(`name='${name.replace(/'/g,"\\'")}' and '${parent}' in parents and mimeType='application/vnd.google-apps.folder' and trashed=false`);const found=await drive<{files:{id:string}[]}>(token,`files?q=${q}&fields=files(id)&pageSize=10`);if(found.files[0])return found.files[0].id;const created=await drive<{id:string}>(token,"files?fields=id",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({name,mimeType:"application/vnd.google-apps.folder",parents:[parent]})});return created.id;}
export async function getOrCreateDriveFolder(token:string,name:string,parentId="root"){return folder(token,name.trim()||"Uncategorized",parentId);}
export async function createDriveShortcut(token:string,targetFileId:string,name:string,parentId:string){
  const q=encodeURIComponent("mimeType='application/vnd.google-apps.shortcut' and shortcutDetails.targetId='"+targetFileId+"' and trashed=false");
  const found=await drive<{files:{id:string;name:string;parents?:string[]}[]}>(token,"files?q="+q+"&fields=files(id,name,parents)&pageSize=100");
  const existing=found.files[0];
  if(existing){
    const oldParents=(existing.parents||[]).filter(parent=>parent!==parentId);
    const params=new URLSearchParams();
    if(!(existing.parents||[]).includes(parentId))params.set("addParents",parentId);
    if(oldParents.length)params.set("removeParents",oldParents.join(","));
    if(existing.name!==name||params.toString()){
      const query=params.toString();
      const url="https://www.googleapis.com/drive/v3/files/"+encodeURIComponent(existing.id)+(query?"?"+query+"&fields=id,name,parents":"?fields=id,name,parents");
      const updated=await fetch(url,{method:"PATCH",headers:{Authorization:"Bearer "+token,"Content-Type":"application/json"},body:JSON.stringify({name})});
      if(!updated.ok)throw new Error("Drive shortcut update failed ("+updated.status+").");
      const result=await updated.json() as {id:string;name:string};
      for(const duplicate of found.files.slice(1))await deleteDriveFile(token,duplicate.id);
      return result;
    }
    for(const duplicate of found.files.slice(1))await deleteDriveFile(token,duplicate.id);
    return existing;
  }
  return drive<{id:string;name:string}>(token,"files?fields=id,name",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({name,mimeType:"application/vnd.google-apps.shortcut",parents:[parentId],shortcutDetails:{targetId:targetFileId}})});
}
export async function uploadBlob(token:string,name:string,blob:Blob,parentId?:string){const parent=parentId||await folder(token,"ColorNest");const q=encodeURIComponent("name='" + name.replace(/'/g, "\\'") + "' and '" + parent + "' in parents and trashed=false");const found=await drive<{files:{id:string}[]}>(token,"files?q="+q+"&fields=files(id)&pageSize=5");if(found.files[0]){const updated=await fetch("https://www.googleapis.com/upload/drive/v3/files/"+found.files[0].id+"?uploadType=media&fields=id,name,mimeType,size,modifiedTime",{method:"PATCH",headers:{Authorization:"Bearer "+token,"Content-Type":blob.type||"application/octet-stream"},body:blob});if(!updated.ok)throw new Error("Drive update failed ("+updated.status+").");return updated.json() as Promise<{id:string;name:string}>;}const metadata={name,parents:[parent]};const boundary="colornest_"+crypto.randomUUID();const body=new Blob([`--${boundary}\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n${JSON.stringify(metadata)}\r\n--${boundary}\r\nContent-Type: ${blob.type||"application/octet-stream"}\r\n\r\n`,blob,`\r\n--${boundary}--`]);const r=await fetch("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,mimeType,size,modifiedTime",{method:"POST",headers:{Authorization:`Bearer ${token}`,"Content-Type":`multipart/related; boundary=${boundary}`},body});if(!r.ok)throw new Error(`Drive upload failed (${r.status}).`);return r.json() as Promise<{id:string;name:string}>;}
export async function listColorNestFiles(token:string){const q=encodeURIComponent("name='ColorNest' and mimeType='application/vnd.google-apps.folder' and trashed=false");const roots=await drive<{files:{id:string}[]}>(token,`files?q=${q}&fields=files(id)&pageSize=10`);if(!roots.files.length)return [];const parent=roots.files[0].id;const q2=encodeURIComponent(`'${parent}' in parents and trashed=false`);return (await drive<{files:{id:string;name:string;mimeType:string;size?:string;modifiedTime?:string}[]}>(token,`files?q=${q2}&fields=files(id,name,mimeType,size,modifiedTime)&pageSize=1000&orderBy=name`)).files;}

export async function listDriveFolder(token:string,folderId="root",search=""):Promise<{id:string;name:string;mimeType:string;size?:string;modifiedTime?:string}[]>{
  const clauses=[`'${folderId}' in parents`,"trashed=false"];
  const term=search.trim().replace(/\\/g,"\\\\").replace(/'/g,"\\'");
  if(term)clauses.push(`name contains '${term}'`);
  const q=encodeURIComponent(clauses.join(" and "));
  const result=await drive<{files:{id:string;name:string;mimeType:string;size?:string;modifiedTime?:string}[]}>(token,`files?q=${q}&fields=files(id,name,mimeType,size,modifiedTime)&pageSize=1000&orderBy=folder,name`);
  return result.files||[];
}
export async function downloadDriveFile(token:string,id:string){const r=await fetch(`https://www.googleapis.com/drive/v3/files/${encodeURIComponent(id)}?alt=media`,{headers:{Authorization:`Bearer ${token}`}});if(!r.ok)throw new Error(`Drive download failed (${r.status}).`);return r.blob();}
export async function transferDriveFile(sourceToken:string,targetToken:string,file:{id:string;name:string}){const blob=await downloadDriveFile(sourceToken,file.id);return uploadBlob(targetToken,file.name,blob);}

export async function deleteDriveFile(token:string,id:string){const r=await fetch(`https://www.googleapis.com/drive/v3/files/${encodeURIComponent(id)}`,{method:"DELETE",headers:{Authorization:`Bearer ${token}`}});if(!r.ok&&r.status!==404)throw new Error(`Google Drive delete failed (${r.status}).`);}
