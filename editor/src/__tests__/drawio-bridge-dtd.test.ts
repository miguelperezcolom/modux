import { describe, expect, it } from 'vitest';
import { fromMx } from '../drawio/bridge.js';

const neverParse = class {
  parseFromString(): Document {
    throw new Error('the parser must not see this document');
  }
};

describe('fromMx', () => {
  it('refuses a document that declares a DTD (entity expansion)', () => {
    const bomb =
      '<?xml version="1.0"?><!DOCTYPE lolz [<!ENTITY lol "lol"><!ENTITY lol2 "&lol;&lol;">]>' +
      '<mxGraphModel><root>&lol2;</root></mxGraphModel>';
    expect(() => fromMx(bomb, () => 'x', neverParse)).toThrow(/DTD/);
  });
});
