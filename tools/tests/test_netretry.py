import email.message
import importlib.util
import io
import unittest
import urllib.error
from pathlib import Path
from unittest import mock

spec = importlib.util.spec_from_file_location('netretry', Path(__file__).parents[1] / 'netretry.py')
netretry = importlib.util.module_from_spec(spec)
spec.loader.exec_module(netretry)


def http_error(code, retry_after=None):
    headers = email.message.Message()
    if retry_after:
        headers['Retry-After'] = retry_after
    return urllib.error.HTTPError('https://example.test/x', code, 'x', headers, io.BytesIO(b''))


class RetryTests(unittest.TestCase):
    def test_429_is_retried_and_waits_as_asked(self):
        pauses = []
        with mock.patch('urllib.request.urlopen', side_effect=[http_error(429, '7'), http_error(503), 'response']):
            self.assertEqual(netretry.urlopen('https://example.test/x', sleep=pauses.append), 'response')
        self.assertEqual(pauses, [7.0, 15])

    def test_real_errors_are_not_retried(self):
        with mock.patch('urllib.request.urlopen', side_effect=http_error(404)) as opened:
            with self.assertRaises(urllib.error.HTTPError):
                netretry.urlopen('https://example.test/x', sleep=lambda seconds: None)
        self.assertEqual(opened.call_count, 1)

    def test_gives_up_after_the_last_attempt(self):
        with mock.patch('urllib.request.urlopen', side_effect=http_error(429)) as opened:
            with self.assertRaises(urllib.error.HTTPError):
                netretry.urlopen('https://example.test/x', attempts=3, sleep=lambda seconds: None)
        self.assertEqual(opened.call_count, 3)

    def test_network_drops_are_retried(self):
        with mock.patch('urllib.request.urlopen', side_effect=[urllib.error.URLError('reset'), 'ok']):
            self.assertEqual(netretry.urlopen('https://example.test/x', sleep=lambda seconds: None), 'ok')


if __name__ == '__main__':
    unittest.main()
