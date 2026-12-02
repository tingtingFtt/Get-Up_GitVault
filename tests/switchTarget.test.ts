import './dom';
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {sameSwitchTarget,switchTarget} from '../src/utils/switchTarget';
test('a reserved bare name may resume as an owned URL or owner/repo while another repository remains blocked',()=>{
 const previous={mode:'create' as const,name:'Xin_Copy'};
 for(const name of ['xin_copy','ME/xin_copy','https://github.com/me/xin_copy.git'])assert.equal(sameSwitchTarget(previous,switchTarget(name,'me','existing'),'me'),true);
 assert.equal(sameSwitchTarget(previous,{owner:'other',repo:'xin_copy'},'me'),false);
 assert.equal(sameSwitchTarget({...previous,expectedId:77},{id:99,owner:'me',repo:'Xin_Copy'},'me'),false);
 assert.equal(sameSwitchTarget({...previous,expectedId:77},{id:77,owner:'me',repo:'renamed'},'me'),true);
 assert.throws(()=>switchTarget('../bad','me','create'));assert.throws(()=>switchTarget('https://evil.test/me/repo','me','existing'));
});
