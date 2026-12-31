import {test} from 'node:test';
import assert from 'node:assert/strict';
import {normalize, GET} from './api/weather.js';
test('normalizes only valid fresh data', () => {
  const now=1798747200000, current={temperature_2m:7.2,weather_code:3,is_day:0,time:now/1000};
  assert.deepEqual(normalize({current},now),{schema:1,temperature_c:7.2,weather_code:3,is_day:0,observed_at:now/1000,location:'Liverpool',source:'Open-Meteo'});
  assert.throws(()=>normalize({current:{...current,time:current.time-7200}},now));
  assert.throws(()=>normalize({current:{...current,weather_code:999}},now));
  assert.throws(()=>normalize({current:{...current,temperature_2m:null}},now));
});
test('does not accept arbitrary locations or cache errors', async () => {
  const response=await GET(new Request('https://example.test/api/weather?location=elsewhere'));
  assert.equal(response.status,400);
  assert.equal(response.headers.get('Cache-Control'),'no-store');
});
