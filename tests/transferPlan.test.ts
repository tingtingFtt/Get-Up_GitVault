import {test} from 'node:test';
import assert from 'node:assert/strict';
import {shouldUseArchive,shouldUseNativeBlobDelta} from '../src/utils/transferPlan';
test('download plans favor large initial archives and preserve small incremental downloads',()=>{
 const mib=1024*1024;const huge={size:400*mib},small=Array.from({length:32},()=>({size:100}));
 assert.equal(shouldUseArchive([huge,...small],small),false);
 assert.equal(shouldUseArchive([huge,...small],[huge]),true);
 assert.equal(shouldUseArchive(small,small),true);
 assert.equal(shouldUseArchive(small,small.slice(0,13)),true);
 assert.equal(shouldUseArchive(small,[]),false);
 assert.equal(shouldUseArchive([{size:0}],[{size:0}]),false);
});

test('existing snapshots transfer only changed bodies even when a small archive would be cheaper in requests',()=>{
 const entries=Array.from({length:32},()=>({size:100}));
 assert.equal(shouldUseArchive(entries,entries.slice(0,16),true),false);
 assert.equal(shouldUseArchive(entries,entries,true),true);
});

test('native small deltas avoid a cold full pack while large, unknown-size and initial transfers remain streamed',()=>{
 const entries=Array.from({length:100},()=>({size:1024*1024}));
 assert.equal(shouldUseNativeBlobDelta(entries,entries.slice(0,4)),true);
 assert.equal(shouldUseNativeBlobDelta(entries,entries.slice(0,17)),false);
 assert.equal(shouldUseNativeBlobDelta(entries,[]),false);
 assert.equal(shouldUseNativeBlobDelta(entries,entries),false);
 assert.equal(shouldUseNativeBlobDelta(entries,[{}]),false);
 assert.equal(shouldUseNativeBlobDelta(entries,Array.from({length:33},()=>({size:0}))),false);
});

test('small native updates do not use full-tree REST writes for a large snapshot',async()=>{
 const {shouldUseNativePushDelta}=await import('../src/utils/transferPlan');
 const files=Array.from({length:3780},(_,i)=>({path:'file-'+i,sha:'a',size:100}));
 assert.equal(shouldUseNativePushDelta(files,files.map((f,i)=>i===0?{...f,sha:'b'}:f)),false);
 assert.equal(shouldUseNativePushDelta(files.slice(0,20),files.slice(0,20).map((f,i)=>i===0?{...f,sha:'b'}:f)),true);
});
