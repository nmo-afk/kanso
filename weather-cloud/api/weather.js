// Request-driven and cached; no scheduler, database, credentials or billable services.
const codes = new Set([0,1,2,3,45,48,51,53,55,56,57,61,63,65,66,67,71,73,75,77,80,81,82,85,86,95,96,99]);
const upstream = 'https://api.open-meteo.com/v1/forecast?latitude=53.43&longitude=-2.95&current=temperature_2m,weather_code,is_day&timeformat=unixtime&timezone=UTC';
export function normalize(payload, now = Date.now()) {
  const c = payload?.current;
  if (!c || !Number.isFinite(c.temperature_2m) || c.temperature_2m < -100 || c.temperature_2m > 70 ||
      !codes.has(c.weather_code) || ![0,1].includes(c.is_day) || !Number.isSafeInteger(c.time) ||
      c.time * 1000 > now + 15 * 60_000 || now - c.time * 1000 >= 2 * 60 * 60_000) {
    throw new Error('Invalid or stale Open-Meteo data');
  }
  return {schema:1, temperature_c:c.temperature_2m, weather_code:c.weather_code,
    is_day:c.is_day, observed_at:c.time, location:'Liverpool', source:'Open-Meteo'};
}
export async function GET(request) {
  if (request && new URL(request.url).search) return Response.json({error:'No parameters required'}, {status:400,headers:{'Cache-Control':'no-store'}});
  try {
    const result = await fetch(upstream, {signal:AbortSignal.timeout(6500)});
    if (!result.ok) throw new Error('Upstream HTTP '+result.status);
    return Response.json(normalize(await result.json()), {headers:{
      'Cache-Control':'public, max-age=0, s-maxage=600, stale-while-revalidate=60',
      'X-Weather-Source':'Open-Meteo'
    }});
  } catch (err) {
    console.warn('Weather unavailable:', err.message);
    return Response.json({error:'Weather temporarily unavailable'}, {status:503,headers:{'Cache-Control':'no-store'}});
  }
}
