"""Ask the site with the arrivals (sofiatraffic.bg) the same question as the app.

The answer tells a broken app from a site that is down, and from a night without vehicles.
"""
import http.cookiejar
import json
import urllib.parse
import urllib.request

from device import Skip

SITE = "https://www.sofiatraffic.bg/bg"


def vehicles(stop):
    """The numbers of the vehicles that come to this stop now. Skip when the site does not answer."""
    cookies = http.cookiejar.CookieJar()
    web = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cookies))
    try:
        web.open(f"{SITE}/get-envs", timeout=15).close()
        token = next(urllib.parse.unquote(cookie.value) for cookie in cookies if cookie.name == "XSRF-TOKEN")
        question = urllib.request.Request(f"{SITE}/trip/getVirtualTable", data=json.dumps({"stop": stop}).encode(),
                                          headers={"content-type": "application/json", "x-xsrf-token": token})
        with web.open(question, timeout=15) as reply:
            answer = json.loads(reply.read())
        found = answer.values() if isinstance(answer, dict) else answer  # no vehicles: an empty list
        return {vehicle["name"] for vehicle in found if vehicle["details"]}
    except (OSError, ValueError, KeyError, TypeError, StopIteration) as error:
        raise Skip(f"the site sofiatraffic.bg does not answer: {type(error).__name__} {error}")
