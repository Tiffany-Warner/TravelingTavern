// A small stand-in for a page's elements: enough for bridge.js to find, click, mark and watch them. Nothing is drawn.
'use strict';

/** Whether [element] matches one part of a selector, such as `.mes[mesid="3"]`. */
function matchesPart(element, part) {
    if (part === '*') return true;
    const pieces = part.match(/^[a-z]+\d?|#[\w-]+|\.[\w-]+|\[[^\]]+\]/gi) || [];
    if (pieces.join('') !== part) throw new Error('The stand-in page cannot read the selector ' + part);
    return pieces.every((piece) => {
        if (piece[0] === '#') return element.id === piece.slice(1);
        if (piece[0] === '.') return element.classList.contains(piece.slice(1));
        if (piece[0] !== '[') return element.tagName === piece.toUpperCase();
        const [, name, value] = /^\[([\w-]+)(?:="([^"]*)")?\]$/.exec(piece);
        return element.hasAttribute(name) && (value === undefined || element.getAttribute(name) === value);
    });
}

function matches(element, selector) {
    return selector.split(',').some((one) => {
        const parts = one.trim().split(/\s+/);
        if (!matchesPart(element, parts.pop())) return false;
        let above = element.parentElement;
        while (parts.length && above) {
            if (matchesPart(above, parts[parts.length - 1])) parts.pop();
            above = above.parentElement;
        }
        return parts.length === 0;
    });
}

/** The page's `Element`, `Event`, `MutationObserver` and `document`. */
function makeDom() {
    const watches = [];

    /** Tells the observers of [target] what changed, a moment later as a browser does. */
    function changed(target, kind, name) {
        watches.filter(({ element, options }) => {
            const isSeen = element === target || (options.subtree && element.contains(target));
            if (!isSeen || !options[kind]) return false;
            return kind !== 'attributes' || !options.attributeFilter || options.attributeFilter.includes(name);
        }).forEach((watch) => queueMicrotask(() => { if (watches.includes(watch)) watch.observer.callback(); }));
    }

    class MutationObserver {
        constructor(callback) { this.callback = callback; }
        observe(element, options) { watches.push({ observer: this, element, options }); }
        disconnect() {
            for (let i = watches.length - 1; i >= 0; i--) if (watches[i].observer === this) watches.splice(i, 1);
        }
    }

    class Element {
        constructor(tag) {
            this.tagName = tag.toUpperCase();
            this.attributes = {};
            this.children = [];
            this.parentElement = null;
            this.listeners = {};
            this.dataset = {};
            this.value = '';
            this.textContent = '';
            this.scrollTop = this.scrollHeight = this.clientHeight = 0;
            const classes = new Set();
            this.classList = {
                add: (name) => { classes.add(name); }, remove: (name) => { classes.delete(name); }, contains: (name) => classes.has(name),
                toggle: (name, on) => { if (on === undefined ? !classes.has(name) : on) classes.add(name); else classes.delete(name); },
            };
            const element = this;
            this.style = new Proxy({
                setProperty(name, value) { this[name] = value; }, removeProperty(name) { delete this[name]; }, getPropertyValue(name) { return this[name] || ''; },
            }, {
                get: (style, name) => (name in style ? style[name] : ''),
                set: (style, name, value) => { style[name] = value; changed(element, 'attributes', 'style'); return true; },
            });
        }
        get id() { return this.attributes.id || ''; }
        set id(value) { this.attributes.id = value; }
        set className(value) { value.split(/\s+/).forEach((name) => this.classList.add(name)); }
        get isConnected() { return document.contains(this); }
        get lastElementChild() { return this.children[this.children.length - 1] || null; }
        getAttribute(name) { return this.hasAttribute(name) ? this.attributes[name] : null; }
        hasAttribute(name) { return Object.hasOwn(this.attributes, name); }
        setAttribute(name, value) { this.attributes[name] = String(value); changed(this, 'attributes', name); }
        removeAttribute(name) { delete this.attributes[name]; changed(this, 'attributes', name); }
        contains(other) { return other === this || this.children.some((child) => child.contains(other)); }
        appendChild(child) {
            child.remove();
            child.parentElement = this;
            this.children.push(child);
            changed(this, 'childList');
            return child;
        }
        remove() {
            const parent = this.parentElement;
            if (!parent) return;
            parent.children.splice(parent.children.indexOf(this), 1);
            this.parentElement = null;
            changed(parent, 'childList');
        }
        before(...added) { this.placeBeside(0, added); }
        after(...added) { this.placeBeside(1, added); }
        placeBeside(offset, added) {
            const all = this.parentElement.children;
            all.splice(all.indexOf(this) + offset, 0, ...added);
            added.forEach((child) => { child.parentElement = this.parentElement; });
        }
        matches(selector) { return matches(this, selector); }
        closest(selector) { return this.matches(selector) ? this : this.parentElement && this.parentElement.closest(selector); }
        querySelectorAll(selector) {
            return this.children.flatMap((child) => (child.matches(selector) ? [child] : []).concat(child.querySelectorAll(selector)));
        }
        querySelector(selector) { return this.querySelectorAll(selector)[0] || null; }
        addEventListener(type, listener, options) {
            const all = (this.listeners[type] ||= []);
            const added = options && options.once ? (event) => { this.removeEventListener(type, added); listener.call(this, event); } : listener;
            if (options && options.capture) all.unshift(added); else all.push(added);
        }
        removeEventListener(type, listener) { this.listeners[type] = (this.listeners[type] || []).filter((one) => one !== listener); }
        dispatchEvent(event) {
            event.target ||= this;
            (this.listeners[event.type] || []).slice().forEach((listener) => { if (!event.isStopped) listener.call(this, event); });
            if (event.bubbles && this.parentElement) this.parentElement.dispatchEvent(event);
            return true;
        }
        click() { this.dispatchEvent(new Event('click', { bubbles: true })); }
        getBoundingClientRect() { return { top: 0, bottom: 0, height: 0 }; }
        scrollTo() {}
    }

    class Event {
        constructor(type, options) { this.type = type; this.bubbles = !!(options && options.bubbles); }
        preventDefault() {}
        stopPropagation() { this.bubbles = false; }
        stopImmediatePropagation() { this.bubbles = false; this.isStopped = true; }
    }

    const document = new Element('html');
    document.documentElement = document;
    document.head = document.appendChild(new Element('head'));
    document.body = document.appendChild(new Element('body'));
    document.readyState = 'complete';
    document.createElement = (tag) => new Element(tag);
    document.getElementById = (id) => document.querySelector('#' + id);

    /** Adds an element to [parent] (the body), from a selector such as `div#chat` or `button.mes_edit`. */
    function add(selector, parent) {
        const [, tag, id, classes] = /^([a-z]*\d?)(?:#([\w-]+))?((?:\.[\w-]+)*)$/.exec(selector);
        const element = new Element(tag || 'div');
        if (id) element.id = id;
        classes.split('.').filter(Boolean).forEach((name) => element.classList.add(name));
        return (parent || document.body).appendChild(element);
    }

    return { document, Element, Event, MutationObserver, add };
}

module.exports = { makeDom };
