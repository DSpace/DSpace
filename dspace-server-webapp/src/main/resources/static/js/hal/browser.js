/***********************************
 * Customized version of the HAL Browser browser.js provided from https://github.com/mikekelly/hal-browser
 * Copyright (c) 2012 Mike Kelly, http://stateless.co/
 * MIT LICENSE: https://github.com/mikekelly/hal-browser/blob/master/MIT-LICENSE.txt)
 *
 * This DSpace version of browser.js has been customized to include:
 *     * Only http(s) URLs on the same origin as this page may be loaded from the address-bar fragment
 *       (prevents loading attacker-controlled JSON via data: URIs or cross-origin URLs)
 ***********************************/
HAL.Browser = Backbone.Router.extend({
  initialize: function(opts) {
    opts = opts || {};

    var vent = _.extend({}, Backbone.Events),
    $container = opts.container || $('#browser');

    this.entryPoint = opts.entryPoint || '/';

    // TODO: don't hang currentDoc off namespace
    vent.bind('response', function(e) {
      window.HAL.currentDocument = e.resource || {};
    });

    vent.bind('location-go', _.bind(this.loadUrl, this));

    HAL.client = new HAL.Http.Client({ vent: vent });

    var browser = new HAL.Views.Browser({ vent: vent, entryPoint: this.entryPoint });
    browser.render()

    $container.html(browser.el);
    vent.trigger('app:loaded');

    if (window.location.hash === '') {
      window.location.hash = this.entryPoint;
    }

    if(location.hash.slice(1,9) === 'NON-GET:') {
      var nonGetUrl = location.hash.slice(9);
      if (this.isSafeUrl(nonGetUrl)) {
        new HAL.Views.NonSafeRequestDialog({
              href: nonGetUrl,
              vent: vent
            }).render({});
      } else {
        this.rejectUrl(nonGetUrl);
      }
    }
  },

  routes: {
    '*url': 'resourceRoute'
  },

  // DSpace update: only allow http(s) URLs on the same origin as this page. Relative URLs are
  // resolved against the page's own URL, so they are same-origin by definition.
  isSafeUrl: function(url) {
    try {
      var parsed = new URL(url, window.location.href);
      return (parsed.protocol === 'http:' || parsed.protocol === 'https:') &&
             parsed.origin === window.location.origin;
    } catch (e) {
      return false;
    }
  },

  // DSpace update: Also add a rejectURL method to provide a warning to the browser console.
  rejectUrl: function(url) {
    console.warn('Refusing to load URL (only same-origin http(s) URLs are allowed): ' + url);
    window.location.hash = this.entryPoint;
  },

  loadUrl: function(url) {
    if (this.getHash() === url) {
      HAL.client.get(url);
    } else {
      window.location.hash = url;
    }
  },

  getHash: function() {
    return window.location.hash.slice(1);
  },

  resourceRoute: function() {
    var url = location.hash.slice(1);
    if (url.slice(0,8) !== 'NON-GET:') {
      // DSpace update : verify URL is safe before loading it. If unsafe, log a rejection to console.
      if (this.isSafeUrl(url)) {
        HAL.client.get(url);
      } else {
        this.rejectUrl(url);
      }
    }
  }
});
