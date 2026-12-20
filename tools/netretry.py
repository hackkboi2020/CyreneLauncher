"""Downloads that wait and try again when a server says "too many requests" (429) or has a temporary problem.

Build servers share addresses, so the odd 429 or 503 is normal; giving up on the first one fails a whole build.
"""
import shutil
import socket
import time
import urllib.error
import urllib.request

RETRY_STATUS = {429, 500, 502, 503, 504}
USER_AGENT = 'CyreneLauncher-build'


def _pause(error, attempt):
    """Seconds to wait: the server's Retry-After when it sends one, otherwise 5, 15, 45... capped at two minutes."""
    headers = getattr(error, 'headers', None)
    asked = headers.get('Retry-After') if headers is not None else None
    try:
        seconds = float(asked) if asked else 0.0
    except ValueError:
        seconds = 0.0
    return min(max(seconds, 5 * 3 ** attempt), 120)


def urlopen(request, timeout=60, attempts=5, sleep=time.sleep):
    if isinstance(request, str):
        request = urllib.request.Request(request, headers={'User-Agent': USER_AGENT})
    elif not request.has_header('User-agent'):
        request.add_header('User-Agent', USER_AGENT)
    for attempt in range(attempts):
        try:
            return urllib.request.urlopen(request, timeout=timeout)
        except urllib.error.HTTPError as error:
            if error.code not in RETRY_STATUS or attempt == attempts - 1:
                raise
            pause = _pause(error, attempt)
            reason = f'HTTP {error.code}'
        except (urllib.error.URLError, socket.timeout, ConnectionError) as error:
            if attempt == attempts - 1:
                raise
            pause = 5 * 3 ** attempt
            reason = str(error)
        print(f'download: {reason} from {request.full_url}; trying again in {pause:.0f}s ({attempt + 2}/{attempts})', flush=True)
        sleep(pause)


def urlretrieve(url, path, timeout=60, attempts=5, sleep=time.sleep):
    with urlopen(url, timeout, attempts, sleep) as response, open(path, 'wb') as target:
        shutil.copyfileobj(response, target)
    return path
