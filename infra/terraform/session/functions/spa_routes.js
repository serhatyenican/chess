// CloudFront Function on the frontend's requests (#122). Page addresses such as /games/<id> aren't files in the
// bucket: send every path without a file extension to index.html, and React Router shows the right page. Files
// (/assets/index-abc123.js, /favicon.svg) pass through. API paths never get here, they have their own behavior.
function handler(event) {
  var request = event.request;
  var lastSegment = request.uri.split('/').pop();
  if (lastSegment.indexOf('.') === -1) {
    request.uri = '/index.html';
  }
  return request;
}
