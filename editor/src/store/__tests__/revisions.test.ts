import { expect, it } from 'vitest';
import { ModelStore } from '../store.js';
import { applyReview, newAnalysis } from '../design-review.js';
import { architecture, choices, compareAnalysis } from '../revisions.js';

function setup(name: string) {
  return ModelStore.from({ projects: [{ id: name, name }] });
}

it('filters by code and origin, remaps requirement references and refuses silent replacements', () => {
  const local = setup('local'), source = setup('reference');
  for (let i=0; i<17; i++) applyReview(source,newAnalysis(source,'Sales '+i,'Objective','REF'+i+' | Sell'+i+' | Approved'));
  const [selected] = choices(local,source,'ref16','Reference');
  expect(selected.item.name).toBe('Sales 16');
  const before = source.toData();
  const review = compareAnalysis(local,source,selected.item);
  applyReview(local,review);
  const [uc] = local.all('useCases');
  expect(local.all('requirements')[0]).toMatchObject({projectId:'local',resolvedByIds:[uc.id]});
  expect(uc.id).not.toBe(source.all('useCases')[16].id);
  expect(compareAnalysis(local,source,selected.item).commands).toEqual([]);
  expect(choices(local,source,'REF16','Local')).toHaveLength(1);
  expect(source.toData()).toEqual(before);
  local.patch('useCases',uc.id,{description:'Local notes'});
  expect(() => compareAnalysis(local,source,selected.item)).toThrow('Different case description');
  local.patch('requirements',local.all('requirements')[0].id,{criterion:'Modified'});
  expect(() => compareAnalysis(local,source,selected.item)).toThrow('REF16 differs');
});

it('creates an independent architecture revision while preserving order, annotations and decisions', () => {
  const store = setup('local');
  store.put('functionalAnalyses',{id:'a',name:'Sales'});
  store.put('decisions',{id:'d',name:'Storage'});
  const views = [{view:'b',comment:'Keep me'}, {view:'gone'}];
  const old = store.put('hlas',{id:'old',name:'Initial',analysisIds:['a'],decisionIds:['d'],views});
  const plan = architecture(store,old,'Revision','New view',['a'],['a','b'],['a','b']);
  expect(plan.lines).toEqual(['Remove · gone','Add · a','Keep · b']);
  applyReview(store,plan);
  expect(store.get('hlas','old')?.views).toEqual(views);
  expect(store.all('hlas')[1]).toMatchObject({views:[views[0],{view:'a'}],decisionIds:['d']});
  expect(() => architecture(store,old,'Next','New view',['a'],['gone'],['a'])).toThrow('Missing view');
});
